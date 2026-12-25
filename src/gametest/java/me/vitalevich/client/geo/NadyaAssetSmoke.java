package me.vitalevich.client.geo;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import me.vitalevich.Core;
import me.vitalevich.Pets;
import me.vitalevich.Stands;
import me.vitalevich.VisualGestures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.CatRenderer;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.client.renderer.entity.WolfRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** Real author-art acceptance, never used on a production server or for a placeholder-only build. */
@SuppressWarnings("UnstableApiUsage")
public final class NadyaAssetSmoke implements FabricClientGameTest {
    private static final List<String> MOBS=List.of("wild_boar","karalyunets","elisey","puff","papa","mge_heavy");
    private static final List<String> NPCS=List.of("Бариста Тейку","Кассир Додо","Мишель","Игорь","Леонид");
    private static final List<String> PAINTINGS=List.of("femboy","photo_1","photo_2","photo_3","photo_4","photo_5");
    private static void require(boolean value,String what){if(!value)throw new AssertionError(what);}
    private static void log(String s){System.out.println("NADYA_ASSET_QA "+s);}
    private static Path capture(ClientGameTestContext ctx,String name){
        var source=ctx.takeScreenshot(name);
        try{
            Path root=Path.of("nadya-asset-evidence");Files.createDirectories(root);
            Path dest=root.resolve(name+".png");Files.copy(source,dest,StandardCopyOption.REPLACE_EXISTING);
            require(Files.size(dest)>500,"Screenshot must contain actual image: "+name);
            return dest;
        }catch(IOException e){throw new AssertionError("Cannot preserve screenshot "+name,e);}
    }
    private static BufferedImage image(Path file){
        try{var png=javax.imageio.ImageIO.read(file.toFile());require(png!=null,"Readable screenshot "+file);return png;}
        catch(IOException e){throw new AssertionError("Cannot decode screenshot "+file,e);}
    }
    private static int changed(Path first,Path second){
        var a=image(first);var b=image(second);require(a.getWidth()==b.getWidth()&&a.getHeight()==b.getHeight(),"Framebuffer dimensions stable");
        int different=0;
        for(int y=a.getHeight()/10;y<a.getHeight()*9/10;y++)for(int x=a.getWidth()/10;x<a.getWidth()*9/10;x++){
            int c=a.getRGB(x,y),d=b.getRGB(x,y);
            int delta=Math.abs(((c>>16)&255)-((d>>16)&255))+Math.abs(((c>>8)&255)-((d>>8)&255))+Math.abs((c&255)-(d&255));
            if(delta>=35)different++;
        }
        return different;
    }
    private static void visibleDifference(Path base,Path actual,String id){
        int different=changed(base,actual);
        require(different>=50,id+": actual central framebuffer must change; changed pixels="+different);
        log(id+" changed framebuffer pixels="+different);
    }
    private static void resource(Minecraft mc,String id){
        var loc=ResourceLocation.parse(id);require(mc.getResourceManager().getResource(loc).isPresent(),"Missing real client resource "+id);
    }
    private static void checkAllBaked(ClientGameTestContext ctx){
        var all=new ArrayList<>(GeoAssetContract.STANDS);all.addAll(MOBS);
        ctx.runOnClient(mc->{for(String id:all){
            resource(mc,GeoAssetContract.modelFile(id));resource(mc,GeoAssetContract.animationFile(id));resource(mc,GeoAssetContract.textureFile(id));
            require(GeoRuntime.readyFor(id),id+": actual GeckoLib geometry/animation bake and readable texture must be ready");
            var actual=GeoRuntime.animationStates(id);
            require(actual.containsAll(GeoAssetContract.states(id)),id+": incomplete baked states "+actual+" wanted "+GeoAssetContract.states(id));
            log(id+" baked "+actual.size()+" states");
        }});
    }
    private static GeoRuntime.RenderWitness await(ClientGameTestContext ctx,int entity,boolean stand,String id,String state){
        ctx.waitFor(mc->{var w=GeoRuntime.renderWitness(entity,stand);return w!=null&&w.assetId().equals(id)&&w.state().equals(state)&&w.frames()>0&&w.bones()>0;},300);
        var w=ctx.computeOnClient(mc->GeoRuntime.renderWitness(entity,stand));
        require(w!=null&&w.assetId().equals(id)&&w.state().equals(state)&&w.bones()>0,id+": render witness "+state);
        log(id+" real render state="+state+" frames="+w.frames()+" bones="+w.bones()+" poseHash="+w.poseHash());return w;
    }
    private static void animated(ClientGameTestContext ctx,int entity,boolean stand,GeoRuntime.RenderWitness first){
        ctx.waitFor(mc->{var w=GeoRuntime.renderWitness(entity,stand);return w!=null&&w.assetId().equals(first.assetId())&&w.frames()>first.frames()&&w.poseHash()!=first.poseHash();},120);
        log(first.assetId()+" actual animated bone poseHash advanced");
    }
    private static void packet(TestSingleplayerContext world,int id,int action){
        world.getServer().runOnServer(server->{var p=server.getPlayerList().getPlayers().getFirst();ServerPlayNetworking.send(p,new Stands.Visual(p.getId(),id,action,0));});
    }
    private static void fixture(TestSingleplayerContext world,ClientGameTestContext ctx){
        world.getServer().runCommand("gamerule doDaylightCycle false");world.getServer().runCommand("gamerule doWeatherCycle false");
        world.getServer().runCommand("gamerule doMobSpawning false");world.getServer().runCommand("weather clear");world.getServer().runCommand("time set 6000");
        world.getServer().runOnServer(server->{
            var p=server.getPlayerList().getPlayers().getFirst();var l=p.level();var center=p.blockPosition();
            for(int x=-7;x<=7;x++)for(int z=-7;z<=7;z++){
                l.setBlockAndUpdate(center.offset(x,-1,z),Blocks.SMOOTH_STONE.defaultBlockState());
                for(int y=0;y<6;y++)l.setBlockAndUpdate(center.offset(x,y,z),Blocks.AIR.defaultBlockState());
            }
            p.connection.teleport(center.getX()+.5,center.getY(),center.getZ()+.5,0,0);
            p.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Core.item("glasses")));p.inventoryMenu.broadcastChanges();
            p.getTags().removeIf(t->t.startsWith("ability")||t.equals("stand_active"));
        });
        ctx.runOnClient(mc->{mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);mc.options.hideGui=true;mc.player.setYRot(0);mc.player.setXRot(0);});
        ctx.waitFor(mc->mc.player!=null&&mc.level.getBlockState(mc.player.blockPosition().below()).is(Blocks.SMOOTH_STONE),400);
        ctx.waitTicks(12);
    }
    private static void stands(TestSingleplayerContext world,ClientGameTestContext ctx){
        final int entity=ctx.computeOnClient(mc->mc.player.getId());
        Path base=capture(ctx,"stand-baseline");
        for(int i=0;i<GeoAssetContract.STANDS.size();i++){
            int index=i;String id=GeoAssetContract.STANDS.get(i);
            world.getServer().runOnServer(server->{var p=server.getPlayerList().getPlayers().getFirst();p.getTags().removeIf(t->t.startsWith("ability")||t.equals("stand_active"));p.addTag("ability"+index);});
            // Actual command toggles the server-side summoned state, not a local fake renderer.
            world.getServer().runCommand("execute as @a run stand summon");
            await(ctx,entity,true,id,"summon");
            packet(world,i,2);await(ctx,entity,true,id,"use");
            packet(world,i,3);await(ctx,entity,true,id,"extra");
            // Periodic server idle must be selected after the real gesture lifetime.
            var idle=await(ctx,entity,true,id,"idle");animated(ctx,entity,true,idle);
            visibleDifference(base,capture(ctx,"stand-"+id),id);
            world.getServer().runCommand("execute as @a run stand summon");
            await(ctx,entity,true,id,"dismiss");
            ctx.waitFor(mc->GeoRuntime.localVisual(entity)==null,150);
        }
        world.getServer().runOnServer(server->{var p=server.getPlayerList().getPlayers().getFirst();p.getTags().removeIf(t->t.startsWith("ability")||t.equals("stand_active"));});
        ctx.runOnClient(mc->{mc.options.setCameraType(CameraType.FIRST_PERSON);mc.player.setYRot(0);mc.player.setXRot(0);});ctx.waitTicks(5);
    }
    private static EntityType<? extends Mob> mobType(String id){return switch(id){
        case "wild_boar"->EntityType.GOAT;case "karalyunets","papa"->EntityType.VILLAGER;case "elisey"->Pets.ELISEY;case "puff"->Pets.PUFF;case "mge_heavy"->EntityType.IRON_GOLEM;default->throw new AssertionError(id);};}
    private static String mobName(String id){return switch(id){case "wild_boar"->"Дикий кабан";case "karalyunets"->"Каралюнец";case "papa"->"Папа";case "elisey"->"Елисей Фембойчик";case "puff"->"Пушок";default->"MGE Heavy";};}
    private static int spawn(TestSingleplayerContext world,EntityType<? extends Mob> type,String name,double x,double z){
        return world.getServer().computeOnServer(server->{var p=server.getPlayerList().getPlayers().getFirst();var m=type.create(p.level(),EntitySpawnReason.COMMAND);
            require(m!=null,"Create real test mob "+name);m.setNoAi(true);m.setPersistenceRequired();m.setCustomName(Component.literal(name));
            m.setPos(p.getX()+x,p.getY(),p.getZ()+z);m.setYRot(180);require(p.level().addFreshEntity(m),"Spawn real test mob "+name);return m.getId();});
    }
    private static void discard(TestSingleplayerContext world,int id){world.getServer().runOnServer(server->{var p=server.getPlayerList().getPlayers().getFirst();var e=p.level().getEntity(id);if(e!=null)e.discard();});}
    private static void mobs(TestSingleplayerContext world,ClientGameTestContext ctx){
        Map<String,String> gestures=Map.of("wild_boar","ram","karalyunets","chat_cast","puff","tame","papa","grow","mge_heavy","attack","elisey","hurt");
        for(String id:MOBS){
            Path base=capture(ctx,"before-mob-"+id);int eid=spawn(world,mobType(id),mobName(id),.8,3.8);
            ctx.waitFor(mc->mc.level.getEntity(eid) instanceof Mob,200);
            ctx.runOnClient(mc->{var e=mc.level.getEntity(eid);var replacement=GeoRuntime.replacement(e);
                require(replacement instanceof GeoVisualRenderer,"Loaded author renderer must not fall back for "+id);
                require(mc.getEntityRenderDispatcher().getRenderer(e)==replacement,"Actual dispatcher selected author renderer for "+id);});
            var idle=await(ctx,eid,false,id,"idle");animated(ctx,eid,false,idle);
            visibleDifference(base,capture(ctx,"mob-"+id),id);
            String gesture=gestures.get(id);
            world.getServer().runOnServer(server->{var p=server.getPlayerList().getPlayers().getFirst();var e=p.level().getEntity(eid);
                if(id.equals("elisey"))((Mob)e).hurtServer(p.level(),p.damageSources().playerAttack(p),1.0f);
                else VisualGestures.emit(e,gesture);});
            await(ctx,eid,false,id,gesture);capture(ctx,"mob-"+id+"-"+gesture);
            discard(world,eid);ctx.waitFor(mc->mc.level.getEntity(eid)==null,200);
        }
        var ids=new ArrayList<Integer>();for(int i=0;i<NPCS.size();i++)ids.add(spawn(world,EntityType.VILLAGER,NPCS.get(i),(i-2)*1.5,5));
        ctx.waitFor(mc->ids.stream().allMatch(id->mc.level.getEntity(id) instanceof Mob),200);
        ctx.runOnClient(mc->{for(int id:ids){var e=mc.level.getEntity(id);
            require(GeoRuntime.replacement(e)==null&&VillagerRenderer.class.isInstance(mc.getEntityRenderDispatcher().getRenderer(e)),"Service NPC remains genuine vanilla villager: "+e.getName().getString());}});
        ctx.waitTicks(5);capture(ctx,"vanilla-npc-row");ids.forEach(id->discard(world,id));ctx.waitTicks(6);
    }
    private static int pet(TestSingleplayerContext world,String type,String variant){
        world.getServer().runCommand("execute at @a run summon minecraft:"+type+" ~1 ~ ~4 {variant:\"nadyamod:"+variant+"\",NoAI:1b,Tags:[\"nadya_qa_pet\"]}");
        return world.getServer().computeOnServer(server->{var p=server.getPlayerList().getPlayers().getFirst();return p.level().getEntitiesOfClass(Mob.class,p.getBoundingBox().inflate(10),e->e.getTags().contains("nadya_qa_pet")).stream().findFirst().orElseThrow().getId();});
    }
    private static String wolfTexture(Minecraft mc,int id){
        var wolf=(Wolf)mc.level.getEntity(id);var renderer=WolfRenderer.class.cast(mc.getEntityRenderDispatcher().getRenderer(wolf));
        return renderer.getTextureLocation(renderer.createRenderState(wolf,0)).toString();
    }
    private static void pets(TestSingleplayerContext world,ClientGameTestContext ctx){
        int cat=pet(world,"cat","grey_tabby");ctx.waitFor(mc->mc.level.getEntity(cat) instanceof Cat,200);
        ctx.runOnClient(mc->{var c=(Cat)mc.level.getEntity(cat);require(c.getVariant().is(Core.id("grey_tabby")),"Client cat must use actual custom variant");
            var renderer=CatRenderer.class.cast(mc.getEntityRenderDispatcher().getRenderer(c));require(renderer.getTextureLocation(renderer.createRenderState(c,0)).toString().equals("nadyamod:textures/entity/cat/grey_tabby.png"),"Native cat renderer selected supplied UV texture");});
        capture(ctx,"native-cat-grey-tabby");discard(world,cat);ctx.waitTicks(5);
        int wolf=pet(world,"wolf","samoyed");ctx.waitFor(mc->mc.level.getEntity(wolf) instanceof Wolf,200);
        ctx.waitFor(mc->wolfTexture(mc,wolf).equals("nadyamod:textures/entity/wolf/samoyed.png"),200);capture(ctx,"native-wolf-wild");
        world.getServer().runOnServer(server->{var p=server.getPlayerList().getPlayers().getFirst();((Wolf)p.level().getEntity(wolf)).tame(p);});
        ctx.waitFor(mc->wolfTexture(mc,wolf).equals("nadyamod:textures/entity/wolf/samoyed_tame.png"),200);capture(ctx,"native-wolf-tame");
        world.getServer().runOnServer(server->{var p=server.getPlayerList().getPlayers().getFirst();var w=(Wolf)p.level().getEntity(wolf);w.setTame(false,true);w.setRemainingPersistentAngerTime(200);w.setPersistentAngerTarget(p.getUUID());});
        ctx.waitFor(mc->wolfTexture(mc,wolf).equals("nadyamod:textures/entity/wolf/samoyed_angry.png"),200);capture(ctx,"native-wolf-angry");discard(world,wolf);
    }
    private static void paintings(TestSingleplayerContext world,ClientGameTestContext ctx){
        List<Integer> ids=world.getServer().computeOnServer(server->{var p=server.getPlayerList().getPlayers().getFirst();var l=p.level();var base=p.blockPosition();List<Integer> items=new ArrayList<>();
            for(int i=0;i<PAINTINGS.size();i++){
                var target=base.offset((i%3-1)*2,1+i/3,5);l.setBlockAndUpdate(target.relative(Direction.SOUTH),Blocks.STONE.defaultBlockState());
                var variant=l.registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT).getOrThrow(ResourceKey.create(Registries.PAINTING_VARIANT,Core.id(PAINTINGS.get(i))));
                var painting=new Painting(l,target,Direction.NORTH,variant);require(painting.survives()&&l.addFreshEntity(painting),"Place real painting "+PAINTINGS.get(i));items.add(painting.getId());
            }return items;});
        ctx.waitFor(mc->ids.stream().allMatch(id->mc.level.getEntity(id) instanceof Painting),200);
        ctx.runOnClient(mc->{for(int i=0;i<ids.size();i++){
            String expected=PAINTINGS.get(i);var painting=(Painting)mc.level.getEntity(ids.get(i));var variant=painting.getVariant().value();
            require(variant.assetId().equals(Core.id(expected)),"Client painting data is not fallback: "+expected);
            require(mc.getPaintingTextures().get(variant).contents().name().equals(Core.id(expected)),"Actual atlas sprite resolved custom painting: "+expected);
        }});ctx.waitTicks(6);capture(ctx,"all-six-custom-paintings");
    }
    @Override public void runTest(ClientGameTestContext ctx){
        try(TestSingleplayerContext world=ctx.worldBuilder().setUseConsistentSettings(true).create()){
            ctx.waitFor(mc->mc.level!=null&&mc.player!=null&&mc.screen==null&&!mc.level.getBlockState(mc.player.blockPosition().below()).isAir(),400);
            fixture(world,ctx);checkAllBaked(ctx);stands(world,ctx);mobs(world,ctx);pets(world,ctx);paintings(world,ctx);
            ctx.runOnClient(mc->mc.options.hideGui=false);
        }
        log("NADYA_ASSET_SMOKE_PASSED: 15 stands five states each with actual rendered bones, six author mobs with animated render witness, five native villagers, actual cat/wolf textures and six custom painting atlas sprites");
    }
}
