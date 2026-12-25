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
    private static void check(ClientGameTestContext ctx,String seed,boolean explore){
        try(TestSingleplayerContext world=ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(ui->ui.setSeed(seed)).create()){
            // Navigation needs a real connected player, synced item and destination terrain, not
            // completion of every background render chunk (slow software GL on normal terrain).
            ctx.waitFor(mc->mc.level!=null&&mc.player!=null&&mc.player.getInventory().countItem(Items.COMPASS)==1,400);
            require(world.getServer().computeOnServer(s->s.overworld().getSeed())==Long.parseLong(seed),"Actual requested world seed");
            System.out.println("NADYA_NATURAL_TEIKU_JOIN seed="+seed+" initialCompasses=1");
            if(explore){
                // Low-distance fresh worlds may have no safe loaded site. Verify the compass
                // and actual command honestly report pending before ordinary exploration.
                boolean pending=world.getServer().computeOnServer(s->{
                    var p=s.getPlayerList().getPlayers().getFirst();
                    if(Places.locate(p,"teiku")!=null)return false;
                    for(int i=0;i<p.getInventory().getContainerSize();i++){
                        var item=p.getInventory().getItem(i);
                        if(Places.isGuide(item)){
                            var tracker=item.get(DataComponents.LODESTONE_TRACKER);
                            if(tracker==null||tracker.target().isPresent())throw new AssertionError("Pending guide must not indicate a fictitious site");
                            var before=p.position();
                            try{if(s.getCommands().getDispatcher().execute("nadya tp teiku",p.createCommandSourceStack())!=0||!before.equals(p.position()))throw new AssertionError("Pending Teiku cannot teleport");}
                            catch(com.mojang.brigadier.exceptions.CommandSyntaxException e){throw new AssertionError(e);}
                            return true;
                        }
                    }
                    throw new AssertionError("Initial guide missing");
                });
                // Vanilla client requests a larger loaded area, not direct chunk generation.
                ctx.runOnClient(mc->mc.options.renderDistance().set(8));
                if(pending){
                    // Move a real connected player into an adjacent already loaded chunk,
                    // triggering the same bounded search resumption as exploration in play.
                    ctx.waitTicks(20);
                    require(world.getServer().computeOnServer(s->{
                        var p=s.getPlayerList().getPlayers().getFirst();var l=s.overworld();
                        for(int[] d:new int[][]{{16,0},{-16,0},{0,16},{0,-16}}){
                            int x=p.blockPosition().getX()+d[0],z=p.blockPosition().getZ()+d[1];
                            if(l.getChunkSource().getChunkNow(x>>4,z>>4)==null)continue;
                            int y=l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
                            var feet=new BlockPos(x,y,z);
                            if(!l.getBlockState(feet).isAir()||!l.getBlockState(feet.above()).isAir()||!l.getFluidState(feet.below()).isEmpty())continue;
                            p.teleportTo(x+.5,y,z+.5);return true;
                        }
                        return false;
                    }),"Low-distance player explored an already loaded adjacent chunk");
                }
                System.out.println("NADYA_NATURAL_TEIKU_LOW_VIEW seed="+seed+" honestPending="+pending);
            }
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
    @Override public void runTest(ClientGameTestContext ctx){
        // The default headless client distance (5) may leave all safe candidates unloaded.
        // Match a normal player view-distance instead of forcing chunks from the worldgen code.
        int original=ctx.computeOnClient(mc->mc.options.renderDistance().get());
        try{
            ctx.runOnClient(mc->mc.options.renderDistance().set(8));
            check(ctx,"1",false);check(ctx,"42",false);
            ctx.runOnClient(mc->mc.options.renderDistance().set(2));
            check(ctx,"42",true);
        }finally{ctx.runOnClient(mc->mc.options.renderDistance().set(original));}
    }
}
