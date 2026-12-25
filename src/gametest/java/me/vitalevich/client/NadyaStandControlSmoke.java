package me.vitalevich.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import me.vitalevich.Core;
import me.vitalevich.StandGuide;
import me.vitalevich.Stands;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** Actual default physical key → C2S packet → server-owned state/effect → owner acknowledgement/HUD. */
@SuppressWarnings("UnstableApiUsage")
public final class NadyaStandControlSmoke implements FabricClientGameTest {
    private static void require(boolean value,String what){if(!value)throw new AssertionError(what);}
    private static void await(ClientGameTestContext ctx,int id,int active,int action,int result){
        ctx.waitFor(mc->{var s=StandControlsClient.localStatus();return s!=null&&s.standId()==id&&s.active()==active&&s.lastAction()==action&&s.lastResult()==result;},200);
    }
    @Override public void runTest(ClientGameTestContext ctx){
        try(TestSingleplayerContext world=ctx.worldBuilder().setUseConsistentSettings(true).create()){
            ctx.waitFor(mc->mc.level!=null&&mc.player!=null&&mc.screen==null,400);
            world.getServer().runCommand("gamemode survival @a");
            world.getServer().runOnServer(server->{var p=server.getPlayerList().getPlayers().getFirst();p.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Core.item("glasses")));p.inventoryMenu.broadcastChanges();p.addTag("ability1");});
            ctx.waitFor(mc->{var s=StandControlsClient.localStatus();return s!=null&&s.standId()==1&&s.active()==0&&ClientPlayNetworking.canSend(Stands.Input.TYPE);},200);
            // Use before summon must be rejected, despite our actual survival player owning the stand.
            ctx.getInput().pressKey(GLFW.GLFW_KEY_Z);await(ctx,1,0,StandGuide.USE,0);
            require(!world.getServer().computeOnServer(server->server.getPlayerList().getPlayers().getFirst().hasEffect(MobEffects.INVISIBILITY)),"Dismissed stand cannot apply effect");
            // Explicit info works while dismissed and acknowledged by the real server.
            ctx.getInput().pressKey(GLFW.GLFW_KEY_C);await(ctx,1,0,StandGuide.INFO,1);
            ctx.getInput().pressKey(GLFW.GLFW_KEY_R);await(ctx,1,1,StandGuide.SUMMON,1);
            require(world.getServer().computeOnServer(server->server.getPlayerList().getPlayers().getFirst().getTags().contains("stand_active")),"Actual summon owns authoritative server tag");
            // X is preview only, not immunity/cast/cooldown; it is not a fake successful use.
            ctx.getInput().pressKey(GLFW.GLFW_KEY_X);await(ctx,1,1,StandGuide.EXTRA,1);
            require(ctx.computeOnClient(mc->StandControlsClient.localStatus().cooldown())==0,"Preview has no cooldown");
            require(!world.getServer().computeOnServer(server->server.getPlayerList().getPlayers().getFirst().hasEffect(MobEffects.INVISIBILITY)),"Preview has no immunity effect");
            // Actual use must apply a real server effect and reserve cooldown.
            ctx.getInput().pressKey(GLFW.GLFW_KEY_Z);await(ctx,1,1,StandGuide.USE,1);
            require(world.getServer().computeOnServer(server->server.getPlayerList().getPlayers().getFirst().hasEffect(MobEffects.INVISIBILITY)),"King Crimson actual server invisibility after physical Z");
            require(ctx.computeOnClient(mc->StandControlsClient.localStatus().cooldown())>0,"Actual use updates owner cooldown");
            ctx.takeScreenshot("nadya-stand-functional-hud");
            // Client cannot name a target/player/stand in request, and invalid op changes nothing.
            ctx.runOnClient(mc->ClientPlayNetworking.send(new Stands.Input(9999)));ctx.waitTicks(2);
            require(world.getServer().computeOnServer(server->server.getPlayerList().getPlayers().getFirst().getTags().contains("ability1")),"Invalid packet did not mutate ownership");
            ctx.getInput().pressKey(GLFW.GLFW_KEY_R);await(ctx,1,0,StandGuide.SUMMON,1);
            require(!world.getServer().computeOnServer(server->server.getPlayerList().getPlayers().getFirst().getTags().contains("stand_active")),"R dismissed authoritative stand");
            ctx.takeScreenshot("nadya-stand-dismissed-hud");
            // Rebind using the same API as the controls screen. The obsolete physical
            // key must not issue INFO; the new physical key must receive a server ack.
            var oldBinding=ctx.computeOnClient(mc->KeyBindingHelper.getBoundKeyOf(StandControlsClient.mapping(StandGuide.INFO)));
            try{
                ctx.runOnClient(mc->{StandControlsClient.mapping(StandGuide.INFO).setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_V));KeyMapping.resetMapping();});
                ctx.getInput().pressKey(GLFW.GLFW_KEY_C);ctx.waitTicks(5);
                require(ctx.computeOnClient(mc->StandControlsClient.localStatus().lastAction())==StandGuide.SUMMON,"Old C no longer dispatches remapped INFO");
                ctx.getInput().pressKey(GLFW.GLFW_KEY_V);await(ctx,1,0,StandGuide.INFO,1);
            }finally{ctx.runOnClient(mc->{StandControlsClient.mapping(StandGuide.INFO).setKey(oldBinding);KeyMapping.resetMapping();});}
        }
        System.out.println("NADYA_STAND_CONTROL_SMOKE_PASSED: real survival keys Z/C/R/X/Z/R, C2S acknowledgements and server invisibility/cooldown");
    }
}
