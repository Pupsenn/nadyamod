package me.vitalevich.client;

import me.vitalevich.Core;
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
            ctx.takeScreenshot("nadya-client-phone");
            ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            ctx.waitForScreen(null);
            // Embroidery GUI via actual use callback, no forged screen or artwork.
            held(world,ctx,"embroidery");
            ctx.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            ctx.waitFor(mc->mc.screen!=null&&mc.screen.getTitle().getString().equals("Вышивание"),200);
            ctx.takeScreenshot("nadya-client-embroidery");
            ctx.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
            ctx.waitForScreen(null);
        }
        System.out.println("NADYA_CLIENT_SMOKE_PASSED: integrated world, fallback renderer, HUD state, pose packet, phone, embroidery");
    }
}
