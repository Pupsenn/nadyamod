package me.vitalevich.client;

import me.vitalevich.Core;
import me.vitalevich.Embroidery;
import me.vitalevich.client.geo.GeoRuntime;
import me.vitalevich.client.geo.GeoAssetContract;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.entity.GoatRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** Real integrated client launch; no player-provided art or external server needed. */
@SuppressWarnings("UnstableApiUsage")
public final class NadyaClientSmoke implements FabricClientGameTest {
    private static void require(boolean value,String what){
        if(!value)throw new AssertionError(what);
    }
    private static Entity boar(Minecraft mc){
        if(mc.level==null)return null;
        for(Entity e:mc.level.entitiesForRendering())
            if(e.getType()==EntityType.GOAT&&e.getName().getString().equals("Дикий кабан"))return e;
        return null;
    }
    private static void clickLiteral(ClientGameTestContext ctx,String label){
        ctx.runOnClient(mc->{
            require(mc.screen!=null,"Screen must exist for "+label);
            var button=mc.screen.children().stream().filter(e->e instanceof Button b&&b.getMessage().getString().equals(label))
                .map(e->(Button)e).findFirst().orElseThrow(()->new AssertionError("No actual widget: "+label));
            button.onPress();
        });
    }
    /** A framebuffer assertion, not only packet data: detect both solid cortisol bar colors
     * in the lower HUD region. Tolerance covers software GL color conversion. */
    private static void requireCortisolPixels(java.nio.file.Path screenshot){
        try{
            var png=javax.imageio.ImageIO.read(screenshot.toFile());
            require(png!=null,"HUD screenshot must be a readable PNG");
            int filled=0,empty=0;
            for(int y=png.getHeight()*3/4;y<png.getHeight();y++)for(int x=png.getWidth()/2;x<png.getWidth()*7/8;x++){
                int rgb=png.getRGB(x,y);
                if(near(rgb,0xe887ce))filled++;
                if(near(rgb,0x503e56))empty++;
            }
            require(filled>=5&&empty>=5,"Actual HUD cortisol colors missing: filled="+filled+" empty="+empty);
        }catch(java.io.IOException e){throw new AssertionError("Cannot decode HUD screenshot",e);}
    }
    private static boolean near(int a,int b){
        return Math.abs(((a>>16)&255)-((b>>16)&255))<=8&&Math.abs(((a>>8)&255)-((b>>8)&255))<=8&&Math.abs((a&255)-(b&255))<=8;
    }
    private static void held(TestSingleplayerContext world,ClientGameTestContext ctx,String item){
        world.getServer().runOnServer(server->{
            var p=server.getPlayerList().getPlayers().getFirst();
            p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Core.item(item)));
            p.inventoryMenu.broadcastChanges();
        });
        ctx.waitFor(mc->mc.player!=null&&mc.player.getMainHandItem().is(Core.item(item)),200);
        ctx.runOnClient(mc->mc.player.setXRot(-80f));
        ctx.waitTicks(6);
    }
    private static java.nio.file.Path evidence(ClientGameTestContext ctx,String name){
        var source=ctx.takeScreenshot(name);
        try{var dir=java.nio.file.Path.of("nadya-asset-evidence");java.nio.file.Files.createDirectories(dir);var dest=dir.resolve(name+".png");java.nio.file.Files.copy(source,dest,java.nio.file.StandardCopyOption.REPLACE_EXISTING);return dest;}catch(java.io.IOException e){throw new AssertionError(e);}
    }
    private static void equippedFace(TestSingleplayerContext world,ClientGameTestContext ctx,String key){
        world.getServer().runOnServer(s->{var p=s.getPlayerList().getPlayers().getFirst();p.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Core.item(key)));p.inventoryMenu.broadcastChanges();});
        ctx.waitFor(mc->mc.player.getItemBySlot(EquipmentSlot.HEAD).is(Core.item(key)),200);
        require(ctx.computeOnClient(mc->NadyaModClient.blur())==key.equals("mask"),"Normal glasses/mask blur behavior preserved before screenshot-only inspection");
        ctx.runOnClient(mc->{NadyaModClient.inspectTestHeadwear(true);mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);mc.options.hideGui=true;mc.player.setYRot(0);mc.player.setXRot(0);});
        ctx.waitTicks(8);evidence(ctx,"nadya-face-"+key+"-front");
        ctx.runOnClient(mc->mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK));
        ctx.waitTicks(5);evidence(ctx,"nadya-face-"+key+"-back");
        ctx.runOnClient(mc->{NadyaModClient.inspectTestHeadwear(false);mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);mc.options.hideGui=false;});
    }
    @Override public void runTest(ClientGameTestContext ctx){
        try(TestSingleplayerContext world=ctx.worldBuilder().setUseConsistentSettings(true).create()){
            ctx.waitFor(mc->mc.level!=null&&mc.player!=null&&mc.screen==null&&!mc.level.getBlockState(mc.player.blockPosition().below()).isAir(),400);
            ctx.waitTicks(5);
            world.getServer().runOnServer(server->{
                var p=server.getPlayerList().getPlayers().getFirst();
                p.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Core.item("glasses")));
                p.inventoryMenu.broadcastChanges();
                p.addTag("ability0");
                var goat=EntityType.GOAT.create(p.level(),EntitySpawnReason.COMMAND);
                require(goat!=null,"Create disposable boar stand-in");
                goat.setCustomName(Component.literal("Дикий кабан"));
                goat.setNoAi(true);goat.addTag("nadya_boar");
                goat.setPos(p.getX()+2,p.getY(),p.getZ());
                p.level().addFreshEntity(goat);
            });
            ctx.waitFor(mc->mc.player.getItemBySlot(EquipmentSlot.HEAD).is(Core.item("glasses"))&&!NadyaModClient.blur()&&boar(mc)!=null,400);
            ctx.runOnClient(mc->{
                Entity e=boar(mc);
                require(e!=null,"Named boar synced to real client");
                var selected=mc.getEntityRenderDispatcher().getRenderer(e);
                require(selected!=null,"Entity renderer selected");
                // Current version intentionally has no author geometry/texture. If an
                // author later provides the resource pack, keep the actual render test.
                boolean noArt=mc.getResourceManager().getResource(ResourceLocation.parse(GeoAssetContract.textureFile("wild_boar"))).isEmpty();
                if(noArt){
                    require(GeoRuntime.replacement(e)==null,"Missing author art must not create invalid Geo renderer");
                    require(GoatRenderer.class.isInstance(selected),"Vanilla goat renderer remains usable without art");
                }
            });
            ctx.waitTicks(5);
            ctx.takeScreenshot("nadya-client-fallback");
            // Actual key binding -> C2S command -> server state -> S2C stand visual -> HUD.
            ctx.getInput().pressKey(GLFW.GLFW_KEY_R);
            ctx.waitFor(mc->{var v=GeoRuntime.localVisual(mc.player.getId());return v!=null&&v.standId()==0;},200);
            world.getServer().runCommand("scoreboard players set @a nadya_stress 42");
            ctx.waitFor(mc->{var b=mc.level.getScoreboard();var obj=b.getObjective("nadya_stress");var v=obj==null?null:b.getPlayerScoreInfo(mc.player,obj);return v!=null&&v.value()==42;},200);
            ctx.getInput().pressKey(GLFW.GLFW_KEY_Z);
            ctx.waitFor(mc->{var v=GeoRuntime.localVisual(mc.player.getId());return v!=null&&v.cooldown()>0;},200);
            requireCortisolPixels(ctx.takeScreenshot("nadya-client-hud"));
            // Actual default remappable key -> wheel rendered -> real Button callback -> pose packet.
            ctx.getInput().pressKey(GLFW.GLFW_KEY_RIGHT_BRACKET);
            ctx.waitForScreen(PoseWheel.class);
            ctx.takeScreenshot("nadya-client-pose-wheel");
            clickLiteral(ctx,"Поза 1");
            ctx.waitForScreen(null);
            ctx.waitFor(mc->NadyaModClient.pose(mc.player.getId())==0,200);
            require(world.getServer().computeOnServer(server->me.vitalevich.PlayerPose.posing(server.getPlayerList().getPlayers().getFirst())),"Server actually accepted pose request");
            ctx.getInput().pressKey(GLFW.GLFW_KEY_RIGHT_BRACKET);
            ctx.waitForScreen(PoseWheel.class);
            clickLiteral(ctx,"Прекратить");
            ctx.waitForScreen(null);
            ctx.waitFor(mc->NadyaModClient.pose(mc.player.getId())<0,200);
            // Real use input opens phone from server payload, then client app widgets.
            held(world,ctx,"phone");
            ctx.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            ctx.waitForScreen(EconomyClient.Phone.class);
            clickLiteral(ctx,"Бинарные опционы");
            ctx.waitFor(mc->mc.screen instanceof EconomyClient.Phone p&&p.app,200);
            ctx.waitFor(mc->mc.screen instanceof EconomyClient.Phone f&&f.market!=null&&f.market.prices().length==5&&f.market.prices()[f.asset].length>=2,200);
            int[] sampled=ctx.computeOnClient(mc->{var f=(EconomyClient.Phone)mc.screen;return f.market.prices()[f.asset].clone();});
            ctx.waitFor(mc->mc.screen instanceof EconomyClient.Phone f&&f.market!=null&&!java.util.Arrays.equals(sampled,f.market.prices()[f.asset]),200);
            try{var png=javax.imageio.ImageIO.read(evidence(ctx,"nadya-client-phone").toFile());int rise=0,fall=0;for(int y=0;y<png.getHeight();y++)for(int x=0;x<png.getWidth();x++){int rgb=png.getRGB(x,y);if(near(rgb,0x60efcb))rise++;if(near(rgb,0xe87d91))fall++;}require(rise>8&&fall>8,"Actual price chart renders rising and falling server segments");}catch(java.io.IOException e){throw new AssertionError(e);}
            ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            ctx.waitForScreen(null);
            // Embroidery GUI via actual use callback, no forged screen or artwork.
            held(world,ctx,"embroidery");
            world.getServer().runOnServer(server->{var p=server.getPlayerList().getPlayers().getFirst();p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);p.getInventory().setItem(9,new ItemStack(Core.item("needle")));p.getInventory().setItem(10,new ItemStack(Core.item("thread_2")));p.inventoryMenu.broadcastChanges();});
            ctx.waitFor(mc->!mc.player.isCreative()&&mc.player.getInventory().countItem(Core.item("thread_2"))==1,200);
            ctx.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            ctx.waitForScreen(EmbroideryClient.Loom.class);
            ctx.waitFor(mc->EmbroideryClient.visiblePalette(mc.screen)==(1<<2),200);
            int[] palette=ctx.computeOnClient(mc->{var lo=(EmbroideryClient.Loom)mc.screen;require(lo.paletteColor(0)==3&&lo.paletteColor(1)==0,"Only owned color appears in first compact swatch");return new int[]{lo.x+lo.size/2,lo.y+lo.size*16+lo.size/2,lo.size,mc.getWindow().getGuiScaledWidth(),mc.getWindow().getGuiScaledHeight(),lo.rgb(3)};});
            try{var png=javax.imageio.ImageIO.read(evidence(ctx,"nadya-client-embroidery-palette").toFile());int sx=palette[0]*png.getWidth()/palette[3],sy=palette[1]*png.getHeight()/palette[4];require(near(png.getRGB(sx,sy),palette[5]),"Actual screenshot contains exact owned thread swatch");}catch(java.io.IOException e){throw new AssertionError(e);}
            ctx.runOnClient(mc->{var lo=(EmbroideryClient.Loom)mc.screen;double y=lo.y+lo.size/2.0;lo.mouseClicked(lo.x+lo.size/2.0,y,0);lo.mouseReleased(lo.x+lo.size/2.0,y,0);lo.mouseClicked(lo.x+lo.size*1.5,y,0);lo.mouseReleased(lo.x+lo.size*1.5,y,0);});
            ctx.waitFor(mc->Embroidery.grid(mc.player.getMainHandItem())[0]==3,200);
            ctx.waitTicks(16);
            require(world.getServer().computeOnServer(server->{var cells=Embroidery.grid(server.getPlayerList().getPlayers().getFirst().getMainHandItem());return cells[0]==3&&cells[1]==0;}),"Actual second GUI click during cooldown never replays");
            ctx.runOnClient(mc->{var lo=(EmbroideryClient.Loom)mc.screen;lo.mouseClicked(lo.x+lo.size*2.5,lo.y+lo.size/2.0,0);lo.mouseReleased(lo.x+lo.size*2.5,lo.y+lo.size/2.0,0);});
            ctx.waitFor(mc->Embroidery.grid(mc.player.getMainHandItem())[2]==3,200);
            evidence(ctx,"nadya-client-embroidery");
            ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);ctx.waitForScreen(null);
            ctx.getInput().pressKey(GLFW.GLFW_KEY_R);ctx.waitFor(mc->StandControlsClient.localStatus()!=null&&StandControlsClient.localStatus().active()==0,200);ctx.waitTicks(35);
            equippedFace(world,ctx,"glasses");equippedFace(world,ctx,"mask");equippedFace(world,ctx,"glasses");
            ctx.runOnClient(mc->{var sm=mc.getSoundManager();for(String key:java.util.List.of("judas","bad_romance","say_so","red","blood","night","dream","giraffes"))require(sm.getSoundEvent(Core.id("music_disc."+key))!=null,"Loaded record sound event "+key);
                for(String key:java.util.List.of("to_be_continued","mge.golem_hurt","mge.golem_attack","mge.golem_death"))require(sm.getSoundEvent(Core.id(key))!=null,"Loaded supplied effect "+key);});
            // Real client signing packet from a writable book: existing vanilla signing hook pays base fee once.
            int cashBefore=world.getServer().computeOnServer(s->Core.balance(s.getPlayerList().getPlayers().getFirst()));
            world.getServer().runOnServer(s->{var p=s.getPlayerList().getPlayers().getFirst();p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(net.minecraft.world.item.Items.WRITABLE_BOOK));p.inventoryMenu.broadcastChanges();});
            ctx.waitFor(mc->mc.player.getMainHandItem().is(net.minecraft.world.item.Items.WRITABLE_BOOK),200);
            ctx.runOnClient(mc->mc.player.connection.send(new net.minecraft.network.protocol.game.ServerboundEditBookPacket(mc.player.getInventory().getSelectedSlot(),java.util.List.of("QA text"),java.util.Optional.of("QA signature"))));
            ctx.waitFor(mc->mc.player.getMainHandItem().is(net.minecraft.world.item.Items.WRITTEN_BOOK),200);
            require(world.getServer().computeOnServer(s->Core.balance(s.getPlayerList().getPlayers().getFirst()))==cashBefore+5,"Actual vanilla signing packet paid ordinary five-money honorarium once");
            int prior=ctx.computeOnClient(mc->NadyaModClient.testSoundCalls("to_be_continued"));
            world.getServer().runCommand("kill @a");ctx.waitForScreen(net.minecraft.client.gui.screens.DeathScreen.class);
            ctx.waitFor(mc->NadyaModClient.testSoundCalls("to_be_continued")==prior+1,200);
            ctx.runOnClient(mc->mc.screen.resize(mc,mc.getWindow().getGuiScaledWidth(),mc.getWindow().getGuiScaledHeight()));
            ctx.waitTicks(5);require(ctx.computeOnClient(mc->NadyaModClient.testSoundCalls("to_be_continued"))==prior+1,"Death screen resize does not re-request supplied sound");
            evidence(ctx,"nadya-client-death-audio");

        }
        System.out.println("NADYA_CLIENT_SMOKE_PASSED: integrated world, fallback renderer, HUD state, pose packet, phone, embroidery");
    }
}
