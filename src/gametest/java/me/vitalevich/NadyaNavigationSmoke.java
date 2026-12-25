package me.vitalevich;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/** Real new normal-terrain worlds; no teleport target or site is injected by the fixture. */
@SuppressWarnings("UnstableApiUsage")
public final class NadyaNavigationSmoke implements FabricClientGameTest {
    private static void require(boolean value,String what){if(!value)throw new AssertionError(what);}
    private static void check(ClientGameTestContext ctx,String seed){
        try(TestSingleplayerContext world=ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(ui->ui.setSeed(seed)).create()){
            // Navigation needs a real connected player, synced item and destination terrain, not
            // completion of every background render chunk (slow software GL on normal terrain).
            ctx.waitFor(mc->mc.level!=null&&mc.player!=null&&mc.player.getInventory().countItem(Items.COMPASS)==1,400);
            require(world.getServer().computeOnServer(s->s.overworld().getSeed())==Long.parseLong(seed),"Actual requested world seed");
            System.out.println("NADYA_NATURAL_TEIKU_JOIN seed="+seed+" initialCompasses=1");
            BlockPos site=null;int n=0;
            for(;n<150;n++){
                site=world.getServer().computeOnServer(s->Places.locate(s.getPlayerList().getPlayers().getFirst(),"teiku"));
                if(site!=null)break;
                ctx.waitTicks(20);
            }
            require(site!=null,"No natural nearby Teiku generated for seed "+seed+" after bounded 150s search");
            BlockPos target=site;
            System.out.println("NADYA_NATURAL_TEIKU_SITE seed="+seed+" target="+target+" observedWaitSeconds="+n);
            var spawn=world.getServer().computeOnServer(s->s.overworld().getSharedSpawnPos());
            int ring=Math.max(Math.abs((site.getX()>>4)-(spawn.getX()>>4)),Math.abs((site.getZ()>>4)-(spawn.getZ()>>4)));
            require(ring>=1&&ring<=7&&Math.hypot(site.getX()-spawn.getX(),site.getZ()-spawn.getZ())>=20,"Generated nearby Teiku position outside allowed rings");
            ctx.waitFor(mc->{
                for(int i=0;i<mc.player.getInventory().getContainerSize();i++){
                    var stack=mc.player.getInventory().getItem(i);
                    if(!Places.isGuide(stack))continue;
                    var tracker=stack.get(DataComponents.LODESTONE_TRACKER);
                    if(tracker!=null&&tracker.target().orElse(null)!=null&&tracker.target().orElseThrow().equals(GlobalPos.of(Level.OVERWORLD,target))&&!tracker.tracked())return true;
                }
                return false;
            },200);
            ctx.waitTicks(4);
            require(world.getServer().computeOnServer(s->{var p=s.getPlayerList().getPlayers().getFirst();return p.level().getBlockState(target).is(Blocks.BIRCH_PLANKS)&&p.level().getBlockState(target.above(5)).is(Blocks.LIME_CONCRETE)&&p.level().getBlockState(target.offset(0,0,6)).is(Blocks.SCAFFOLDING)&&p.level().getBlockState(target.offset(-2,1,6)).is(Blocks.SPRUCE_FENCE)&&Places.safeArrival(p,target,0)!=null;}),"Actual generated Teiku has floor, roof, three-wide scaffold access and side rails");
            // Client sent command on actual connection, not an operator command or fake location.
            ctx.runOnClient(mc->mc.player.connection.sendCommand("nadya tp teiku"));
            ctx.waitFor(mc->mc.player.blockPosition().distSqr(target)<36&&mc.level.getBlockState(mc.player.blockPosition().below()).is(Blocks.BIRCH_PLANKS),200);
            require(world.getServer().computeOnServer(s->{var p=s.getPlayerList().getPlayers().getFirst();return p.blockPosition().distSqr(target)<36&&p.level().getBlockState(p.blockPosition().below()).is(Blocks.BIRCH_PLANKS);}),"Actual player command arrived on safe Teiku floor");
            System.out.println("NADYA_NATURAL_TEIKU_PASS seed="+seed+" spawn="+spawn+" site="+site+" ring="+ring+" observedWaitSeconds="+n);
        }
    }
    @Override public void runTest(ClientGameTestContext ctx){check(ctx,"1");check(ctx,"42");}
}
