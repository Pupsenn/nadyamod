package me.vitalevich;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** Independent acceptance scenarios, to be registered as a second fabric-gametest entrypoint. */
public final class NadyaIndependentChecks {
    private static void verify(GameTestHelper t, boolean ok, String message) {
        t.assertTrue(ok,Component.literal(message));
    }

    @GameTest public void pizzasConsumeEightActualBlockInteractions(GameTestHelper t) {
        var p=t.makeMockPlayer(GameType.SURVIVAL);
        var pos=new BlockPos(2,2,2);
        t.setBlock(2,1,2,Blocks.STONE);
        int[] totals={14,16,18,20,20,20};
        for(int i=0;i<totals.length;i++) {
            var block=((BlockItem)Core.item("pizza_"+i)).getBlock();
            t.setBlock(2,2,2,block);
            p.getFoodData().setFoodLevel(20);
            t.useBlock(pos,p);
            verify(t,t.getBlockState(pos).getValue(PizzaBlock.BITES)==0,
                    "Full player cannot consume pizza "+i);
            int total=0;
            for(int bite=0;bite<8;bite++) {
                p.getFoodData().setFoodLevel(0);
                t.useBlock(pos,p);
                int nutrition=p.getFoodData().getFoodLevel();
                verify(t,nutrition>0,"Portion "+bite+" must restore hunger");
                total+=nutrition;
                if(bite<7)
                    verify(t,t.getBlockState(pos).is(block)
                             &&t.getBlockState(pos).getValue(PizzaBlock.BITES)==bite+1,
                            "One and only one portion removed for pizza "+i+" after click "+bite);
                else verify(t,t.getBlockState(pos).isAir(),"Eighth bite removes pizza");
            }
            verify(t,total==totals[i],"Actual hunger restored over eight clicks: "+i+" got "+total);
        }
        t.succeed();
    }


    @GameTest public void payoutAndPersistentAccountAreExact(GameTestHelper t) {
        for(int stake:new int[]{1,5,67,500,1073741823}) {
            verify(t,Economy.payout(stake,true)==2*stake,"Winning payout 2x, stake "+stake);
            verify(t,Economy.payout(stake,false)==0,"Losing payout zero, stake "+stake);
        }
        var a=new Economy.Account();
        var p=t.makeMockServerPlayerInLevel();
        a.stake=67;
        a.asset=2;
        a.direction=-1;
        a.due=123456789L;
        a.streak=-2;
        a.net=-90L;
        a.save(p);
        var again=Economy.get(p);
        verify(t,again.stake==67&&again.asset==2&&again.direction==-1&&again.due==123456789L,
            "Reserved trade survives serialization to the player tag");
        verify(t,again.streak==-2&&again.net==-90L,"Trade history survives serialization");
        again.stake=0;
        again.save(p);
        verify(t,Economy.get(p).stake==0,"Settled trade replaces prior tag instead of duplicating");
        t.succeed();
    }

    @GameTest public void standCooldownSurvivesFreshStateAndRespawn(GameTestHelper t) {
        var old=t.makeMockServerPlayerInLevel();
        var next=t.makeMockServerPlayerInLevel();
        verify(t,Stands.cooldownTicks(false)==200&&Stands.cooldownTicks(true)==140,
            "Tea reduces normal stand cooldown exactly 30%");
        old.addTag("ability4"); old.addTag(Stands.V); old.addTag("cast4");
        Stands.setCooldown(old,140);
        Stands.states.remove(old);
        verify(t,Stands.remaining(old)==140,"Clearing transient state does not reset cooldown");
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.invoker()
            .copyFromPlayer(old,next,false);
        verify(t,Stands.id(next)==4&&next.getTags().contains(Stands.V)&&next.getTags().contains("cast4"),
            "Stand, vampirism and ability achievement progress survive death");
        verify(t,Stands.remaining(next)==140,"Respawned player retains remaining cooldown");
        Stands.setCooldown(next,0);
        verify(t,Stands.remaining(next)==0&&Stands.remaining(old)==140,
            "Player cooldowns independent");
        t.succeed();
    }


    @GameTest public void galleryDoesNotRepeatUntilCollectionComplete(GameTestHelper t) {
        for(int mask=0;mask<32;mask++) {
            java.util.Set<String> known=new java.util.HashSet<>();
            for(int i=0;i<5;i++)if((mask&(1<<i))!=0)known.add((i%2==0?"nadya_hung_photo_":"nadya_owned_photo_")+(i+1));
            for(int start=-7;start<=12;start++) {
                String actual=Gallery.choosePhoto(known,start);
                verify(t,actual.matches("photo_[1-5]"),"Photo ID must be in the actual collection");
                int first=Math.floorMod(start,5);
                String expected="photo_"+(first+1);
                for(int offset=0;offset<5;offset++) {
                    String candidate="photo_"+(1+(first+offset)%5);
                    if(!known.contains("nadya_hung_"+candidate)&&!known.contains("nadya_owned_"+candidate)){expected=candidate;break;}
                }
                verify(t,actual.equals(expected),"Photo selection must not repeat until all five collected; mask "+mask+" start "+start);
                verify(t,known.size()==Integer.bitCount(mask),"Choice does not mutate collection state");
            }
        }
        t.succeed();
    }


    @GameTest public void steelBallThresholdsAndStandRarity(GameTestHelper t) {
        int[] ticks={-1,0,19,20,39,40,59,60,61};
        int[] damage={4,4,4,8,8,12,12,16,16};
        for(int i=0;i<ticks.length;i++)verify(t,StandArtifacts.damageFor(ticks[i])==damage[i],
            "Steel ball charge threshold at "+ticks[i]+" ticks");
        verify(t,Stands.weights.length==15&&java.util.Arrays.stream(Stands.weights).sum()==200,
            "All 15 stands have a normalized probability distribution");
        verify(t,Stands.weights[0]+Stands.weights[1]+Stands.weights[2]==30,
            "Epic chance 15% after successful arrow");
        verify(t,Stands.weights[4]+Stands.weights[5]+Stands.weights[6]+Stands.weights[7]==60,
            "Rare chance 30%");
        verify(t,Stands.weights[9]+Stands.weights[10]+Stands.weights[11]+Stands.weights[12]+Stands.weights[13]==100,
            "Common chance 50%");
        verify(t,Stands.weights[3]+Stands.weights[8]+Stands.weights[14]==10,
            "Legendary chance 5%");
        t.succeed();
    }


    @GameTest public void rewindInventoryNeverRecreatesTransferredGoods(GameTestHelper t) {
        var money=Core.item("money");
        var gem=net.minecraft.world.item.Items.DIAMOND;
        var sword=net.minecraft.world.item.Items.IRON_SWORD;
        ItemStack original=new ItemStack(sword);
        ItemStack changed=original.copy();changed.setDamageValue(1);
        var expected=java.util.List.of(new ItemStack(money,64),new ItemStack(money,3),
            new ItemStack(gem,1),original,ItemStack.EMPTY);
        var same=java.util.List.of(original.copy(),new ItemStack(money,30),
            ItemStack.EMPTY,new ItemStack(gem,1),new ItemStack(money,37));
        verify(t,Stands.sameInventory(expected,same),"Inventory rearrangement and split/merge conserve items");
        verify(t,!Stands.sameInventory(expected,java.util.List.of(original.copy(),
            new ItemStack(money,30),ItemStack.EMPTY,new ItemStack(gem,1),new ItemStack(money,36))),
            "One spent/transferred unit prevents recreating snapshot contents");
        verify(t,!Stands.sameInventory(expected,java.util.List.of(original.copy(),
            new ItemStack(money,30),ItemStack.EMPTY,new ItemStack(gem,1),new ItemStack(money,38))),
            "One extra unit prevents deletion/duplication by rewind");
        verify(t,!Stands.sameInventory(expected,java.util.List.of(changed,
            new ItemStack(money,30),ItemStack.EMPTY,new ItemStack(gem,1),new ItemStack(money,37))),
            "Changed item components (durability) do not get restored by unsafe rewind");
        verify(t,!Stands.sameInventory(expected,java.util.List.of(original.copy(),
            new ItemStack(money,30),ItemStack.EMPTY,new ItemStack(net.minecraft.world.item.Items.EMERALD,1),new ItemStack(money,37))),
            "Equal counts but different item cannot match");
        verify(t,expected.get(0).getCount()==64&&same.get(1).getCount()==30,
            "Conservation comparison is nonmutating");
        t.succeed();
    }

    @GameTest public void moneyStacksAndDebitAreAtomic(GameTestHelper t) {
        var p=t.makeMockServerPlayerInLevel();
        var money=Core.item("money");
        verify(t,money.getDefaultInstance().getMaxStackSize()==64,"Money is physical stack-64 item");
        p.getInventory().setItem(0,new ItemStack(money,64));
        p.getInventory().setItem(1,new ItemStack(money,3));
        verify(t,Core.balance(p)==67,"Balance aggregates two stacks");
        verify(t,!Core.pay(p,-1)&&Core.balance(p)==67,"Negative debit rejected");
        verify(t,!Core.pay(p,68)&&Core.balance(p)==67,"Insufficient debit rejected atomically");
        verify(t,Core.pay(p,65)&&Core.balance(p)==2,"Debit spans stacks exactly");
        verify(t,Core.pay(p,0)&&Core.balance(p)==2,"Zero debit has no side effect");
        verify(t,Core.pay(p,2)&&Core.balance(p)==0,"Exact remaining balance can be spent");
        t.succeed();
    }
}
