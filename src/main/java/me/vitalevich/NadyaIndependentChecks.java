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

    /** The vanilla mock hardcodes creative/non-spectator, so mode-sensitive tests use a
     * genuine connected ServerPlayer in this disposable GameTest world instead. */
    private static net.minecraft.server.level.ServerPlayer modePlayer(GameTestHelper t, GameType type) {
        return modePlayer(t,type,"NadyaQA_"+java.util.UUID.randomUUID().toString().substring(0,8));
    }
    private static net.minecraft.server.level.ServerPlayer modePlayer(GameTestHelper t, GameType type,String name) {
        var level=t.getLevel();var server=level.getServer();
        var uuid=java.util.UUID.randomUUID();
        var profile=new com.mojang.authlib.GameProfile(uuid,name);
        var cookie=net.minecraft.server.network.CommonListenerCookie.createInitial(profile,false);
        var p=new net.minecraft.server.level.ServerPlayer(server,level,profile,cookie.clientInformation());
        var connection=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.getInventory().clearContent();
        setMode(t,p,type);
        return p;
    }
    private static void setMode(GameTestHelper t,net.minecraft.server.level.ServerPlayer p,GameType type) {
        p.setGameMode(type);
        verify(t,p.gameMode.getGameModeForPlayer()==type&&p.isCreative()==(type==GameType.CREATIVE)&&p.isSpectator()==(type==GameType.SPECTATOR),
            "Fixture has real game mode: "+type);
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

    @GameTest public void forbiddenAdvancementCommandCannotGrantProgress(GameTestHelper t) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var p=t.makeMockServerPlayerInLevel();
        var dispatch=p.getServer().getCommands().getDispatcher();
        for(int id:new int[]{130,143,145,146,148,150,151,153,155,164}) {
            boolean before=NadyaMod.done(p,id);
            verify(t,dispatch.execute("nadya_trigger "+id,p.createCommandSourceStack())==0,
                "User command cannot grant achievement "+id);
            verify(t,NadyaMod.done(p,id)==before,"Forbidden command does not change advancement "+id);
        }
        verify(t,dispatch.execute("nadya_trigger 147",p.createCommandSourceStack())==1,
            "Real pose entrypoint is allowed");
        verify(t,NadyaMod.done(p,147),"Pose action grants its exact achievement");
        verify(t,dispatch.execute("nadya_trigger 147",p.createCommandSourceStack())==0,
            "Repeating while pose is active rejects action");
        t.succeed();
    }

    @GameTest public void failedStandActivationCannotAwardOrResetCooldown(GameTestHelper t) {
        var p=t.makeMockServerPlayerInLevel();
        var st=Stands.state(p);
        boolean before=NadyaMod.done(p,132);
        st.cast(p,"use");
        verify(t,Stands.id(p)<0&&!p.getTags().contains("cast4"),"No stand cannot cast");
        p.addTag("ability4");
        st.cast(p,"use");
        verify(t,!p.getTags().contains("cast4")&&Stands.remaining(p)==0,
            "Dismissed stand cannot cast or consume cooldown");
        p.addTag(Stands.ON);
        Stands.setCooldown(p,140);
        st.cast(p,"use");
        verify(t,Stands.remaining(p)==140&&!p.getTags().contains("cast4"),
            "Active cooldown cannot be bypassed");
        Stands.setCooldown(p,0);
        st.cast(p,"extra");
        verify(t,!p.getTags().contains("cast4")&&Stands.remaining(p)==0&&NadyaMod.done(p,132)==before,
            "No eligible owned damage/blocks means no fake success, progress, or cooldown");
        t.succeed();
    }

    @GameTest public void ownBlockEffectsDoNotGriefAndRestoreConsumesMaterial(GameTestHelper t) {
        var p=modePlayer(t,GameType.SURVIVAL);var q=t.makeMockServerPlayerInLevel();
        var pos=t.absolutePos(new BlockPos(2,2,2));
        var state=Blocks.STONE.defaultBlockState();
        t.setBlock(2,2,2,Blocks.STONE);
        var st=Stands.state(p);
        verify(t,!st.eraseOwnBlock(p,pos),"Naturally existing block cannot be erased");
        Stands.recordPlacement(q,pos);
        verify(t,!st.eraseOwnBlock(p,pos),"Other player's block cannot be erased");
        t.setBlock(2,2,2,Blocks.DIRT);
        verify(t,!Stands.ownBlock(q,pos),"Changed block does not match old placement proof");
        t.setBlock(2,2,2,Blocks.AIR);
        var aiming=net.minecraft.world.phys.Vec3.atCenterOf(pos);
        st.broken.addLast(new Stands.Broken(pos,state,p.level().getGameTime()));
        verify(t,!st.restoreBlock(p,aiming)&&p.level().getBlockState(pos).isAir(),
            "Restore without material rejects; no free blocks");
        p.getInventory().setItem(0,new ItemStack(net.minecraft.world.item.Items.STONE,2));
        verify(t,st.restoreBlock(p,aiming)&&p.level().getBlockState(pos).is(Blocks.STONE),
            "Recent own recorded break restored by actual stand method");
        verify(t,p.getInventory().countItem(net.minecraft.world.item.Items.STONE)==1,
            "Restore consumes exactly one matching block item");
        verify(t,!st.restoreBlock(p,aiming)&&p.getInventory().countItem(net.minecraft.world.item.Items.STONE)==1,
            "Replaying restoration does not spend or duplicate material");
        verify(t,st.eraseOwnBlock(p,pos)&&p.level().getBlockState(pos).isAir(),
            "Owner may erase only confirmed own block without drops");
        t.succeed();
    }

    @GameTest public void cortisolCalmIsClamped(GameTestHelper t) {
        var p=t.makeMockServerPlayerInLevel();
        BossSystem.score(p).set(100);
        BossSystem.calm(p,-10);
        verify(t,BossSystem.cortisol(p)==100,"Negative relief must not increase cortisol");
        BossSystem.calm(p,35);
        verify(t,BossSystem.cortisol(p)==65,"Exact amount relieved");
        BossSystem.calm(p,200);
        verify(t,BossSystem.cortisol(p)==0,"Relief clamps at zero");
        t.succeed();
    }


    @GameTest public void posePayloadRejectsInvalidChoiceAndStaleState(GameTestHelper t) {
        var p=modePlayer(t,GameType.SURVIVAL);
        verify(t,!PlayerPose.validChoice(-2)&&!PlayerPose.validChoice(3)&&!PlayerPose.validChoice(Integer.MAX_VALUE),
            "Untrusted packet cannot specify undefined pose IDs");
        verify(t,!PlayerPose.request(p,3)&&!PlayerPose.posing(p),"Invalid pose doesn't create server state");
        verify(t,PlayerPose.request(p,2)&&PlayerPose.posing(p),"One valid pose begins a real temporary action");
        verify(t,!PlayerPose.request(p,1)&&PlayerPose.posing(p),"Second action during pose rejected");
        verify(t,PlayerPose.request(p,-1)&&!PlayerPose.posing(p),"Explicit stop clears active action");
        verify(t,PlayerPose.request(p,0)&&PlayerPose.posing(p),"Player can start again after stop");
        PlayerPose.request(p,-1);
        setMode(t,p,GameType.SPECTATOR);
        verify(t,!PlayerPose.request(p,0)&&!PlayerPose.posing(p),"Spectator cannot start pose");
        t.succeed();
    }


    @GameTest public void bossFightFlagsBelongToExactBossAndParticipant(GameTestHelper t) {
        var first=t.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(1,2,1));
        var second=t.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(3,2,1));
        verify(t,!BossSystem.boss(first),"Ordinary villager isn't a boss");
        first.addTag(BossSystem.K);second.addTag(BossSystem.K);
        verify(t,BossSystem.boss(first)&&BossSystem.boss(second),"Tagged encounter identifies actual custom bosses");
        var a=java.util.UUID.randomUUID();var b=java.util.UUID.randomUUID();
        BossSystem.addFightFlag(first,a,BossSystem.PARTICIPANT);
        BossSystem.addFightFlag(first,a,BossSystem.MAX_REACHED);
        BossSystem.addFightFlag(first,a,BossSystem.INSULT_HEARD);
        BossSystem.addFightFlag(first,a,BossSystem.PLAYER_DAMAGE);
        verify(t,BossSystem.fightFlag(first,a,BossSystem.MAX_REACHED)&&BossSystem.fightFlag(first,a,BossSystem.INSULT_HEARD),
            "Same fight tracks cortisol and exact insult separately");
        verify(t,!BossSystem.fightFlag(second,a,BossSystem.MAX_REACHED)&&!BossSystem.fightFlag(first,b,BossSystem.INSULT_HEARD),
            "No carryover across distinct bosses or participants");
        BossSystem.addFightFlag(first,b,BossSystem.PARTICIPANT);
        verify(t,BossSystem.soloVictory(first,a),"A nearby witness doesn't invalidate solo damage");
        BossSystem.addFightFlag(first,b,BossSystem.PLAYER_DAMAGE);
        verify(t,!BossSystem.soloVictory(first,a),"Damage by another player invalidates solo victory");
        verify(t,!BossSystem.fightFlag(second,a,BossSystem.PLAYER_DAMAGE),"Starting another encounter leaves previous record separate");
        t.succeed();
    }

    @GameTest public void boarStunUsesRealSunflowerInteractionAndDamageWakesIt(GameTestHelper t) {
        var p=t.makeMockServerPlayerInLevel();
        var goat=t.spawn(net.minecraft.world.entity.EntityType.GOAT,new BlockPos(2,2,2));
        goat.addTag(BossSystem.BOAR);
        var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
        var event=net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker();
        p.setItemInHand(hand,new ItemStack(net.minecraft.world.item.Items.STICK));
        event.interact(p,t.getLevel(),hand,goat,null);
        verify(t,!goat.getTags().contains(BossSystem.STOP),"Wrong item does not stun boar");
        p.setItemInHand(hand,new ItemStack(net.minecraft.world.item.Items.SUNFLOWER));
        event.interact(p,t.getLevel(),hand,goat,null);
        verify(t,goat.getTags().contains(BossSystem.STOP)&&NadyaMod.done(p,70),
            "Real sunflower interaction stuns target and awards exact progress");
        goat.hurtServer(t.getLevel(),p.damageSources().playerAttack(p),1.0f);
        verify(t,!goat.getTags().contains(BossSystem.STOP),"Actual damaging hit wakes stunned boar");
        t.succeed();
    }


    @GameTest public void persistedStandCheckpointAndBombAreScopedAndOneShot(GameTestHelper t) {
        var owner=t.makeMockServerPlayerInLevel();var other=t.makeMockServerPlayerInLevel();
        var next=t.makeMockServerPlayerInLevel();var dead=t.makeMockServerPlayerInLevel();
        String dim=Stands.dimension(owner);
        var f=new Stands.Frame(4000,dim,new net.minecraft.world.phys.Vec3(4,64,-2),17f,java.util.List.of(new ItemStack(Core.item("money"),5)));
        String tag=Stands.encodeCheckpoint(f);
        var persisted=Stands.parseCheckpoint(tag);
        verify(t,persisted!=null&&persisted.tick()==4000&&persisted.dimension().equals(dim)&&persisted.hp()==17f&&persisted.pos().equals(f.pos())&&persisted.inventory()==null,
            "Persistent checkpoint has exact safe position/health/time and never reconstructs inventory");
        verify(t,Stands.eligibleFrame(persisted,4000,dim)&&Stands.eligibleFrame(persisted,4040,dim),"Exact 60–62s rewind eligibility bounds");
        verify(t,!Stands.eligibleFrame(persisted,3999,dim)&&!Stands.eligibleFrame(persisted,4041,dim)&&!Stands.eligibleFrame(persisted,4000,"other:dimension"),"Future, stale and cross-dimension snapshot rejected");
        verify(t,Stands.parseCheckpoint(Stands.REWIND_CHECKPOINT+"-1|"+dim+"|NaN|2|3|5")==null,"Malformed or non-finite persisted state rejected");
        owner.addTag(tag);owner.addTag("ability3");
        String token=java.util.UUID.randomUUID().toString();owner.addTag(Stands.BOMB_PENDING+token);
        verify(t,token.equals(Stands.pendingBomb(owner))&&!Stands.consumeBombRight(other,token),"Only owner's pending right can be consumed");
        var copy=net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.invoker();
        copy.copyFromPlayer(owner,next,true);
        copy.copyFromPlayer(owner,dead,false);
        verify(t,next.getTags().contains(tag)&&!dead.getTags().contains(tag),"Checkpoint survives alive copy but is not restored after death");
        verify(t,token.equals(Stands.pendingBomb(next))&&!Stands.consumeBombRight(next,java.util.UUID.randomUUID().toString()),"Bomb token survives reconnect-style state copy and rejects another token");
        verify(t,Stands.consumeBombRight(next,token)&&!Stands.consumeBombRight(next,token)&&Stands.pendingBomb(next)==null,"Exactly one detonation right is consumed; replay fails");
        Stands.clearRewind(next);verify(t,!next.getTags().contains(tag),"Explicit rewind cleanup removes persisted checkpoint");
        t.succeed();
    }


    @GameTest public void actualPhoneTradeReservesOnceAndSettlesExactlyOnce(GameTestHelper t) {
        var p=t.makeMockServerPlayerInLevel();
        var money=Core.item("money");
        p.getInventory().setItem(1,new ItemStack(money,20));
        verify(t,Economy.trade(p,1,7)==0&&Core.balance(p)==20,"Without phone, trade rejected and money retained");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Core.item("phone")));
        verify(t,Economy.trade(p,99,7)==0&&Economy.trade(p,1,-1)==0&&Economy.trade(p,1,21)==0&&Core.balance(p)==20,
            "Invalid asset, negative, and insufficient stakes never debit");
        long before=System.currentTimeMillis();
        verify(t,Economy.trade(p,1,7)==1&&Core.balance(p)==13,"Server accepts and reserves exactly seven physical coins");
        var ticket=Economy.get(p);
        verify(t,ticket.stake==7&&ticket.due>=before+10000&&ticket.due<=System.currentTimeMillis()+10000,
            "Persisted ticket resolves after ten seconds");
        verify(t,Economy.trade(p,2,2)==0&&Core.balance(p)==13&&Economy.get(p).stake==7,
            "Existing pending stake cannot be replaced or double-debited");
        var stale=Economy.get(p);stale.due--;
        verify(t,!Economy.settle(p,stale,true)&&Core.balance(p)==13,"Stale ticket cannot receive payout");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        verify(t,Economy.settle(p,ticket,true)&&Core.balance(p)==27&&Economy.get(p).stake==0,
            "Deterministic settlement branch pays 2× and doesn't depend on still holding phone");
        verify(t,!Economy.settle(p,ticket,true)&&Core.balance(p)==27,"Replay of already settled ticket refuses double payout");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Core.item("phone")));
        verify(t,Economy.trade(p,-2,5)==1&&Core.balance(p)==22,"Second valid trade reserves new stake");
        var loss=Economy.get(p);
        verify(t,Economy.settle(p,loss,false)&&Core.balance(p)==22&&Economy.get(p).net==2&&Economy.get(p).streak==-1,
            "Lost trade pays zero, net +7−5 and streak resets to -1");
        verify(t,!Economy.settle(p,loss,false)&&Core.balance(p)==22,"Lost ticket also cannot replay");
        t.succeed();
    }

    @GameTest public void actualShopClickRejectsStaleMenuAndUnauthorizedTransactions(GameTestHelper t) {
        var p=modePlayer(t,GameType.SURVIVAL);
        var seller=t.spawn(net.minecraft.world.entity.EntityType.VILLAGER,new BlockPos(2,2,2));
        seller.addTag("nadya_npc_0");
        p.setPos(seller.getX(),seller.getY(),seller.getZ());
        var money=Core.item("money");var matcha=Core.item("matcha");var berries=Core.item("raspberry");
        p.getInventory().setItem(1,new ItemStack(money,20));
        p.getInventory().setItem(2,new ItemStack(berries,3));
        var previous=p.containerMenu;
        var shop=new Places.Shop(1,p,seller,0);
        var pickup=net.minecraft.world.inventory.ClickType.PICKUP;
        shop.clicked(0,0,pickup,p);
        verify(t,Core.balance(p)==20&&p.getInventory().countItem(matcha)==0,"Stale/unopened menu cannot buy");
        p.containerMenu=shop;
        shop.clicked(0,1,pickup,p);
        shop.clicked(0,0,net.minecraft.world.inventory.ClickType.QUICK_MOVE,p);
        verify(t,Core.balance(p)==20&&p.getInventory().countItem(matcha)==0,"Right-click/shift-click cannot steal packet GUI item");
        shop.clicked(0,0,pickup,p);
        verify(t,Core.balance(p)==5&&p.getInventory().countItem(matcha)==1,"Real active shop click charges exact price 15 and yields one matcha");
        shop.clicked(0,0,pickup,p);
        verify(t,Core.balance(p)==5&&p.getInventory().countItem(matcha)==1,"Unaffordable second click is atomic");
        shop.clicked(9,0,pickup,p);
        verify(t,Core.balance(p)==6&&p.getInventory().countItem(berries)==2,"Sell one berry for one coin");
        shop.clicked(10,0,pickup,p);
        verify(t,Core.balance(p)==8&&p.getInventory().countItem(berries)==0,"Bulk sale counts only real remaining berries");
        shop.clicked(10,0,pickup,p);
        verify(t,Core.balance(p)==8,"Empty sale cannot generate money");
        p.setPos(seller.getX()+20,seller.getY(),seller.getZ());
        verify(t,!shop.stillValid(p),"Distant vendor invalidates session");
        p.getInventory().setItem(1,new ItemStack(money,64));
        int cash=Core.balance(p);
        shop.clicked(0,0,pickup,p);
        verify(t,Core.balance(p)==cash&&p.getInventory().countItem(matcha)==1,"Distant client can't buy despite funds");
        p.setPos(seller.getX(),seller.getY(),seller.getZ());setMode(t,p,GameType.SPECTATOR);
        verify(t,!shop.stillValid(p),"Spectator explicitly invalidates vendor session");
        shop.clicked(0,0,pickup,p);
        verify(t,Core.balance(p)==cash&&p.getInventory().countItem(matcha)==1,"Spectator cannot transact");
        p.containerMenu=previous;
        t.succeed();
    }


    @GameTest public void embroideryPriceUsesBoundedActualGridAndCorrectItem(GameTestHelper t) {
        var tapestry=new ItemStack(Core.item("tapestry"));
        var data=net.minecraft.core.component.DataComponents.CUSTOM_DATA;
        int[] counts={0,1,15,16,31,32,63,64,127,128,191,192,255,256};
        int[] prices={0,1,1,8,8,16,16,32,32,64,64,96,96,128};
        for(int i=0;i<counts.length;i++){
            byte[] grid=new byte[256];java.util.Arrays.fill(grid,0,counts[i],(byte)16);
            net.minecraft.world.item.component.CustomData.update(data,tapestry,tag->tag.putByteArray("nadya_grid",grid));
            verify(t,Embroidery.stitches(tapestry)==counts[i]&&Embroidery.price(tapestry)==prices[i],
                "Bounded actual valid colored cells, exact price at "+counts[i]);
        }
        byte[] impossible=new byte[256];java.util.Arrays.fill(impossible,(byte)127);
        net.minecraft.world.item.component.CustomData.update(data,tapestry,tag->tag.putByteArray("nadya_grid",impossible));
        verify(t,Embroidery.stitches(tapestry)==0&&Embroidery.price(tapestry)==0,"Forged invalid color IDs cannot generate sales value");
        byte[] oversized=new byte[257];java.util.Arrays.fill(oversized,(byte)1);
        net.minecraft.world.item.component.CustomData.update(data,tapestry,tag->tag.putByteArray("nadya_grid",oversized));
        verify(t,Embroidery.price(tapestry)==0,"Incorrect grid dimensions cannot generate sales value");
        var fake=new ItemStack(net.minecraft.world.item.Items.STICK);byte[] full=new byte[256];java.util.Arrays.fill(full,(byte)1);
        net.minecraft.world.item.component.CustomData.update(data,fake,tag->tag.putByteArray("nadya_grid",full));
        verify(t,Embroidery.price(fake)==0,"Non-embroidery item with valid-looking grid cannot be sold");
        t.succeed();
    }

    @GameTest public void drinksPersistDeadlineAndTeaTransitionUsesServerClock(GameTestHelper t) {
        var p=t.makeMockServerPlayerInLevel();var alive=t.makeMockServerPlayerInLevel();var dead=t.makeMockServerPlayerInLevel();
        long now=Drinks.clock(p);
        Drinks.setValue(p,"matcha",now+9600);Drinks.setValue(p,"cocoa",now+12000);
        Drinks.setValue(p,"last0",now);Drinks.setValue(p,"teaUntil",now+18000);Drinks.setValue(p,"teaPending",now+300);
        verify(t,Drinks.quick(p)&&Drinks.cocoaActive(p)&&!Drinks.teaBoost(p),"Matcha and cocoa active; tea pending 15s before boost");
        var copy=net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.invoker();
        copy.copyFromPlayer(p,alive,true);copy.copyFromPlayer(p,dead,false);
        verify(t,Drinks.clock(alive)==now&&Drinks.value(alive,"teaPending",0)==now+300&&Drinks.quick(alive)&&Drinks.cocoaActive(alive),"Alive copy preserves absolute server-clock deadlines");
        verify(t,!Drinks.quick(dead)&&!Drinks.cocoaActive(dead)&&!Drinks.teaBoost(dead)&&Drinks.value(dead,"last0",-1)==now,"Death clears boosts but keeps historical achievement timing");
        Drinks.setValue(p,"teaPending",now);Drinks.setValue(p,"teaUntil",now+17700);
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON,300));
        Drinks.tick(p);
        verify(t,Drinks.teaBoost(p)&&Drinks.value(p,"teaPending",0)==0&&Drinks.value(p,"teaUntil",0)==now+17700,"At exact pending deadline activates boost for remaining 885s");
        var strength=p.getEffect(net.minecraft.world.effect.MobEffects.STRENGTH);
        var resistance=p.getEffect(net.minecraft.world.effect.MobEffects.RESISTANCE);
        verify(t,strength!=null&&strength.getAmplifier()==1&&resistance!=null&&resistance.getAmplifier()==1&&!p.hasEffect(net.minecraft.world.effect.MobEffects.POISON),"Tea applies Strength/Resistance II and clears poison");
        Drinks.setValue(p,"teaUntil",now);Drinks.setValue(p,"matcha",now);Drinks.setValue(p,"cocoa",now);
        Drinks.tick(p);
        verify(t,!Drinks.teaBoost(p)&&!Drinks.quick(p)&&!Drinks.cocoaActive(p)&&Drinks.value(p,"teaUntil",0)==0,"All deadlines expire at exact server clock boundary");
        t.succeed();
    }

    @GameTest public void actualFinishedEmbroideryMetadataUsesGridAndServerAuthor(GameTestHelper t) {
        var draft=new ItemStack(Core.item("embroidery"));var data=net.minecraft.core.component.DataComponents.CUSTOM_DATA;
        var author=java.util.UUID.randomUUID();
        verify(t,Embroidery.finishDesign(draft,"Untitled","Artist",author,12).isEmpty(),"Blank draft cannot be completed without actual stitches");
        byte[] grid=new byte[256];grid[2]=1;grid[3]=16;grid[4]=17;grid[5]=-1;
        net.minecraft.world.item.component.CustomData.update(data,draft,tag->{
            tag.putByteArray("nadya_grid",grid);tag.putLong("nadya_work_ticks",80);
            tag.putInt("nadya_stitches",256);tag.putInt("nadya_colors",16);tag.putByteArray("threads",new byte[16]);
            tag.putString("arbitrary","must-not-survive");
        });
        String title="🧵".repeat(40);
        var art=Embroidery.finishDesign(draft,title,"Artist",author,1234);
        verify(t,art.is(Core.item("tapestry"))&&art.getCount()==1,"Valid draft creates a single art item");
        var tag=art.get(data).copyTag();String saved=tag.getStringOr("nadya_title","");
        verify(t,saved.codePointCount(0,saved.length())==32&&saved.equals("🧵".repeat(32)),"Unicode title limit preserves whole codepoints");
        verify(t,tag.getStringOr("nadya_author","").equals("Artist")&&tag.getStringOr("nadya_author_id","").equals(author.toString()),"Actual server author name and UUID captured");
        verify(t,tag.getIntOr("nadya_stitches",0)==2&&tag.getIntOr("nadya_colors",0)==2&&Embroidery.stitches(art)==2&&Embroidery.paletteSize(art)==2,"Derived valid cell and palette counts replace forged metadata");
        verify(t,Embroidery.workTicks(art)==80&&tag.getLongOr("nadya_finished_at",0)==1234,"Server accumulated duration and completion timestamp retained");
        verify(t,Embroidery.grid(art)[4]==0&&Embroidery.grid(art)[5]==0&&tag.getByteArray("threads").isEmpty()&&tag.getStringOr("arbitrary","").isEmpty(),"Invalid colors sanitized; reusable budgets and arbitrary components not exported");
        verify(t,art.get(net.minecraft.core.component.DataComponents.LORE)!=null&&art.getHoverName().getString().endsWith(" — Artist"),"Finished art has visible metadata and author name");
        verify(t,Embroidery.addWorkTicks(80,10)==90&&Embroidery.addWorkTicks(80,2)==82&&Embroidery.addWorkTicks(Long.MAX_VALUE-1,10)==Long.MAX_VALUE,"Normal/matcha work clocks and saturation exact");
        verify(t,Embroidery.finishDesign(art,"not a draft","Artist",author,1234).isEmpty(),"Finished object cannot be finished again for duplication");
        t.succeed();
    }

    @GameTest public void brewedOwnershipRequiresBothActualRecipeStagesAndOneCredit(GameTestHelper t) {
        var p=t.makeMockServerPlayerInLevel();var q=t.makeMockServerPlayerInLevel();
        var brew=t.getLevel().potionBrewing();
        var water=net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.POTION,net.minecraft.world.item.alchemy.Potions.WATER);
        var milk=new ItemStack(Core.item("milk"));
        var bases=java.util.List.of(water,milk,milk,water);
        var first=java.util.List.of(net.minecraft.world.item.Items.KELP,net.minecraft.world.item.Items.COCOA_BEANS,net.minecraft.world.item.Items.SUGAR,net.minecraft.world.item.Items.PUFFERFISH);
        var last=java.util.List.of(Core.item("raspberry"),net.minecraft.world.item.Items.SUGAR,net.minecraft.world.item.Items.SLIME_BALL,net.minecraft.world.item.Items.FERMENTED_SPIDER_EYE);
        for(int i=0;i<4;i++){
            var base=bases.get(i).copy();var ingredient1=new ItemStack(first.get(i));var ingredient2=new ItemStack(last.get(i));
            var mid=brew.mix(ingredient1,base);
            verify(t,!BrewAttribution.markOutput(base,ingredient1,mid,p.getUUID()),"Intermediate stage is not a finished personal brew");
            var mixed=brew.mix(ingredient2,mid);
            verify(t,!BrewAttribution.markOutput(mid,ingredient2,mixed,q.getUUID())&&!BrewAttribution.credit(q,mixed),"Mixed-owner final recipe cannot grant personal credit");
            var result=brew.mix(ingredient2,mid);
            verify(t,result.is(Core.item(Drinks.names.get(i))),"Actual vanilla brewing result matches drink "+i);
            verify(t,BrewAttribution.markOutput(mid,ingredient2,result,p.getUUID()),"Both real stages use same owner");
            verify(t,!BrewAttribution.credit(q,result)&&BrewAttribution.credit(p,result)&&!BrewAttribution.credit(p,result),"Wrong owner and replay rejected; rightful brew grants exactly one credit");
            verify(t,!BrewAttribution.credit(p,new ItemStack(Core.item(Drinks.names.get(i)))),"Purchased/untagged drink cannot grant brewing credit");
            if(i<3)verify(t,!NadyaMod.done(p,18),"No completion before four distinct owned drinks");
        }
        verify(t,NadyaMod.done(p,18)&&!NadyaMod.done(q,18),"Only owner of all four actual brewing chains earns achievement");
        var inventory=new net.minecraft.world.SimpleContainer(4);
        inventory.setItem(0,new ItemStack(Core.item("milk")));inventory.setItem(3,new ItemStack(net.minecraft.world.item.Items.SUGAR,2));
        var before=BrewAttribution.snapshot(inventory);
        verify(t,BrewAttribution.sameInputs(before,BrewAttribution.snapshot(inventory)),"Unchanged actual recipe inputs match");
        inventory.getItem(3).shrink(1);
        verify(t,!BrewAttribution.sameInputs(before,BrewAttribution.snapshot(inventory))&&before.get(3).getCount()==2,"Hopper/debit count change invalidates claim; snapshot immutable");
        t.succeed();
    }

    @GameTest public void pendingBossSpawnPersistsAndConsumesExactlyOneTicket(GameTestHelper t) {
        var p=t.makeMockServerPlayerInLevel();var q=t.makeMockServerPlayerInLevel();var next=t.makeMockServerPlayerInLevel();
        var before=p.position();
        try{
            p.setPos(before.x+100000,before.y,before.z+100000);
            // No loaded chunk may be forced just to fulfill the signed book.
            verify(t,!p.level().hasChunkAt(p.blockPosition()),"Disposable test destination is unloaded");
            BossSystem.summon(p);
        }finally{p.setPos(before.x,before.y,before.z);}
        verify(t,BossSystem.pendingSummons(p)==1&&BossSystem.pendingSummons(q)==0,"Failed actual spawn queues exactly one owner ticket");
        verify(t,BossSystem.enqueueSummon(p)&&BossSystem.pendingSummons(p)==2,"Two independent signing requests are preserved");
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.invoker().copyFromPlayer(p,next,false);
        verify(t,BossSystem.pendingSummons(next)==2,"Pending requests survive player respawn");
        verify(t,BossSystem.completeSummon(next)&&BossSystem.pendingSummons(next)==1&&BossSystem.completeSummon(next)&&BossSystem.pendingSummons(next)==0,"Successful spawn consumes one pending request at a time");
        verify(t,!BossSystem.completeSummon(next)&&BossSystem.pendingSummons(q)==0,"No repeat or another player's request consumed");
        // Clear original disposable fixture requests before the next server tick.
        BossSystem.completeSummon(p);BossSystem.completeSummon(p);
        t.succeed();
    }

    @GameTest public void zipperSnapshotAndReplayWindowAreBoundedAndOwnerScoped(GameTestHelper t) {
        var p=t.makeMockServerPlayerInLevel();var q=t.makeMockServerPlayerInLevel();
        String dim=Stands.dimension(p);
        var a=new net.minecraft.world.phys.Vec3(0,64,0);var b=new net.minecraft.world.phys.Vec3(4,64,0);
        var wall=new BlockPos(2,64,0);
        var door=new Stands.Zipper(dim,a,b,wall,true);
        verify(t,Stands.zipperGeometry(door)&&door.equals(Stands.parseZipper(Stands.encodeZipper(door))),"Valid geometry and persistent roundtrip");
        verify(t,Stands.zipperSide(door,a)==0&&Stands.zipperSide(door,b)==1&&Stands.zipperSide(door,new net.minecraft.world.phys.Vec3(100,64,0))==-1,"Only nearby two endpoints belong to zipper");
        verify(t,!Stands.zipperGeometry(new Stands.Zipper(dim,a,new net.minecraft.world.phys.Vec3(20,64,0),wall,true)),"Unbounded traversal rejected");
        verify(t,Stands.saveZipper(p,door)&&door.equals(Stands.getZipper(p))&&Stands.getZipper(q)==null,"One player's persistent zipper not shared with others");
        Stands.clearZipper(p);verify(t,Stands.getZipper(p)==null,"Explicit removal clears marker");
        var who=java.util.UUID.randomUUID();var other=java.util.UUID.randomUUID();
        var tape=new java.util.ArrayList<Stands.ReplayFrame>();
        for(int i=0;i<200;i++)tape.add(new Stands.ReplayFrame(who,i*5,a,0,0,0,a));
        var anchor=tape.get(100);
        tape.add(new Stands.ReplayFrame(other,anchor.tick(),a,0,0,0,b));
        tape.add(new Stands.ReplayFrame(who,5000,a,0,0,0,b));
        var replay=Stands.replayWindow(tape,anchor);
        verify(t,!replay.isEmpty()&&replay.size()<=128&&replay.contains(anchor),"Bounded replay includes requested anchor");
        for(int i=0;i<replay.size();i++){
            verify(t,replay.get(i).player().equals(who)&&replay.get(i).tick()<5000,"Replay belongs to selected actor and excludes disconnected later session");
            if(i>0)verify(t,replay.get(i).tick()>=replay.get(i-1).tick()&&replay.get(i).tick()-replay.get(i-1).tick()<=5,"Chronological contiguous playback");
        }
        t.succeed();
    }


    @GameTest public void teikuGuideIsOneTimeAndTracksRealSite(GameTestHelper t) {
        var p=t.makeMockServerPlayerInLevel(); var q=t.makeMockServerPlayerInLevel();
        p.getInventory().clearContent();p.removeTag("nadya_teiku_compass_granted");
        q.getInventory().clearContent();q.removeTag("nadya_teiku_compass_granted");
        var ordinary=new ItemStack(net.minecraft.world.item.Items.COMPASS);
        p.getInventory().setItem(1,ordinary);
        Places.grantGuide(p,null); Places.grantGuide(p,null);
        verify(t,p.getInventory().countItem(net.minecraft.world.item.Items.COMPASS)==2,"Only one marked guide, normal compass retained");
        ItemStack guide=ItemStack.EMPTY;
        for(int i=0;i<p.getInventory().getContainerSize();i++)if(Places.isGuide(p.getInventory().getItem(i)))guide=p.getInventory().getItem(i);
        var tracker=guide.get(net.minecraft.core.component.DataComponents.LODESTONE_TRACKER);
        verify(t,tracker!=null&&tracker.target().isEmpty()&&!tracker.tracked(),"Pending guide has no fake spawn target");
        BlockPos target=new BlockPos(-351,72,905);
        Places.refreshGuides(p,target);
        tracker=guide.get(net.minecraft.core.component.DataComponents.LODESTONE_TRACKER);
        verify(t,tracker!=null&&tracker.target().orElseThrow().equals(net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD,target))&&!tracker.tracked(),"Guide binds exact real site without lodestone");
        verify(t,ordinary.get(net.minecraft.core.component.DataComponents.LODESTONE_TRACKER)==null&&!Places.isGuide(ordinary),"Ordinary compass untouched");
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.invoker().copyFromPlayer(p,q,false);
        verify(t,q.getTags().contains("nadya_teiku_compass_granted"),"COPY_FROM actually restores grant tag");
        Places.grantGuide(q,target);
        verify(t,q.getInventory().countItem(net.minecraft.world.item.Items.COMPASS)==0,"Respawn without old inventory never regrants");
        var other=t.makeMockServerPlayerInLevel();other.getInventory().clearContent();other.removeTag("nadya_teiku_compass_granted");Places.grantGuide(other,target);
        verify(t,other.getInventory().countItem(net.minecraft.world.item.Items.COMPASS)==1,"Separate player receives own guide");
        t.succeed();
    }
    @GameTest public void teikuCandidateRingsAndOldSavedSitesAreStable(GameTestHelper t) {
        var spawn=new BlockPos(-37,81,63);var seen=new java.util.HashSet<BlockPos>();
        for(int n=0;n<224;n++){
            var pos=Places.Sites.candidate(spawn,0,n);
            verify(t,seen.add(pos),"No repeated Teiku candidates within complete search");
            int ring=Math.max(Math.abs((pos.getX()>>4)-(spawn.getX()>>4)),Math.abs((pos.getZ()>>4)-(spawn.getZ()>>4)));
            verify(t,ring>=1&&ring<=7&&Math.floorMod(pos.getX(),16)==8&&Math.floorMod(pos.getZ(),16)==8,"Candidates center bounded loaded chunk footprint");
            if(n<120)verify(t,ring<=5,"First five rings prioritized");
        }
        verify(t,Places.Sites.candidate(spawn,0,224).equals(Places.Sites.candidate(spawn,0,0)),"Bounded deterministic cycle");
        var old=new BlockPos(900,65,-600);var dodo=new BlockPos(-200,75,400);
        var sites=new Places.Sites(java.util.List.of(old.asLong(),dodo.asLong()));
        sites.generate(t.getLevel());
        verify(t,old.equals(sites.position(0))&&dodo.equals(sites.position(1)),"Old save coordinates never relocated by generation");
        t.succeed();
    }

    @GameTest public void actualTravelCommandsRejectMissingAndUnsafeSites(GameTestHelper t) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var p=modePlayer(t,GameType.SURVIVAL);var l=t.getLevel();
        var sites=l.getServer().overworld().getDataStorage().computeIfAbsent(Places.Sites.TYPE);
        var backup=new java.util.ArrayList<Long>(sites.positions);
        var dispatch=p.getServer().getCommands().getDispatcher();
        var base=t.absolutePos(new BlockPos(2,2,1));var roof=base.above(5);
        var oldRoof=l.getBlockState(roof);
        try{
            sites.positions.set(0,Long.MIN_VALUE);sites.positions.set(1,Long.MIN_VALUE);
            var before=p.position();
            verify(t,dispatch.execute("nadya tp teiku",p.createCommandSourceStack())==0&&before.equals(p.position()),"Missing Teiku cannot teleport");
            verify(t,dispatch.execute("nadya tp dodo",p.createCommandSourceStack())==0&&before.equals(p.position()),"Missing Dodo cannot teleport");
            sites.positions.set(0,base.asLong());sites.positions.set(1,base.asLong());
            t.setBlock(2,2,1,Blocks.STONE);
            verify(t,dispatch.execute("nadya tp teiku",p.createCommandSourceStack())==0&&before.equals(p.position()),"Damaged site cannot teleport");
            t.setBlock(2,2,1,Blocks.BIRCH_PLANKS);l.setBlock(roof,Blocks.LIME_CONCRETE.defaultBlockState(),3);
            // Single verified interior destination. No other candidate within fixture uses a birch floor.
            var feet=base.offset(0,1,2);
            l.setBlock(feet.below(),Blocks.BIRCH_PLANKS.defaultBlockState(),3);
            l.setBlock(feet,Blocks.STONE.defaultBlockState(),3);l.setBlock(base.above(),Blocks.STONE.defaultBlockState(),3);
            verify(t,dispatch.execute("nadya tp teiku",p.createCommandSourceStack())==0&&before.equals(p.position()),"Existing but fully blocked site cannot teleport");
            l.setBlock(feet,Blocks.AIR.defaultBlockState(),3);l.setBlock(feet.above(),Blocks.AIR.defaultBlockState(),3);
            verify(t,dispatch.execute("nadya tp teiku",p.createCommandSourceStack())==1,"Teiku command succeeds at safe existing saved site");
            verify(t,p.blockPosition().equals(feet),"Player moved to verified interior point");
            l.setBlock(roof,Blocks.ORANGE_CONCRETE.defaultBlockState(),3);
            verify(t,dispatch.execute("nadya tp dodo",p.createCommandSourceStack())==1&&p.blockPosition().equals(feet),"Dodo uses same safe validation and actual dispatcher");
            setMode(t,p,GameType.SPECTATOR);before=p.position();
            verify(t,dispatch.execute("nadya tp dodo",p.createCommandSourceStack())==0&&before.equals(p.position()),"Spectator refused without movement");
        }finally{sites.positions.clear();sites.positions.addAll(backup);l.setBlock(roof,oldRoof,3);}
        t.succeed();
    }

    @GameTest public void actualRaspberryFeatureIsRegisteredInElevenBiomes(GameTestHelper t) {
        var registry=t.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME);
        var feature=net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.PLACED_FEATURE,Core.id("raspberries"));
        var yes=java.util.List.of(net.minecraft.world.level.biome.Biomes.PLAINS,net.minecraft.world.level.biome.Biomes.SUNFLOWER_PLAINS,net.minecraft.world.level.biome.Biomes.FOREST,net.minecraft.world.level.biome.Biomes.FLOWER_FOREST,net.minecraft.world.level.biome.Biomes.BIRCH_FOREST,net.minecraft.world.level.biome.Biomes.OLD_GROWTH_BIRCH_FOREST,net.minecraft.world.level.biome.Biomes.DARK_FOREST,net.minecraft.world.level.biome.Biomes.MEADOW,net.minecraft.world.level.biome.Biomes.TAIGA,net.minecraft.world.level.biome.Biomes.OLD_GROWTH_PINE_TAIGA,net.minecraft.world.level.biome.Biomes.OLD_GROWTH_SPRUCE_TAIGA);
        var no=java.util.List.of(net.minecraft.world.level.biome.Biomes.DESERT,net.minecraft.world.level.biome.Biomes.OCEAN,net.minecraft.world.level.biome.Biomes.NETHER_WASTES,net.minecraft.world.level.biome.Biomes.THE_END);
        for(var biome:yes)verify(t,registry.getOrThrow(biome).value().getGenerationSettings().features().stream().flatMap(s->s.stream()).anyMatch(holder->holder.is(feature)),"Real registered raspberry feature: "+biome.location());
        for(var biome:no)verify(t,registry.getOrThrow(biome).value().getGenerationSettings().features().stream().flatMap(s->s.stream()).noneMatch(holder->holder.is(feature)),"No raspberries in ineligible biome: "+biome.location());
        t.succeed();
    }

    @GameTest public void actualEmbroideryPaletteAndCooldownCannotQueueClicks(GameTestHelper t) {
        var p=modePlayer(t,GameType.SURVIVAL);
        var work=new ItemStack(Core.item("embroidery"));
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,work);
        p.getInventory().setItem(1,new ItemStack(Core.item("needle")));
        p.getInventory().setItem(2,new ItemStack(Core.item("thread_2")));
        verify(t,Embroidery.availableColors(p,work)==(1<<2),"Only actually owned thread appears in survival palette");
        verify(t,!Embroidery.accept(p,new Embroidery.Action(3,5,""))&&Embroidery.stitches(work)==0,"Forged unavailable color ignored");
        verify(t,Embroidery.accept(p,new Embroidery.Action(0,3,"")),"First actual stitch accepted");
        verify(t,Embroidery.grid(work)[0]==3&&p.getInventory().countItem(Core.item("thread_2"))==0,"First stitch consumes one spool and changes cell immediately");
        verify(t,Embroidery.availableColors(p,work)==(1<<2),"Remaining in-hoop thread bank keeps that color available");
        verify(t,Embroidery.cooldownRemaining(p)>0&&!Embroidery.accept(p,new Embroidery.Action(1,3,"")),"Click during cooldown ignored, never queued");
        verify(t,!Embroidery.accept(p,new Embroidery.Action(2,0,"")),"Erase input also respects cooldown");
        var copy=t.makeMockServerPlayerInLevel();net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.invoker().copyFromPlayer(p,copy,false);
        verify(t,Embroidery.cooldownRemaining(copy)>0,"Respawn never bypasses accepted stitch cooldown");
        t.runAfterDelay(12,()->{
            verify(t,Embroidery.cooldownRemaining(p)==0&&Embroidery.grid(work)[1]==0&&Embroidery.grid(work)[2]==0,"Cooldown elapsed without deferred edits");
            verify(t,Embroidery.acceptLine(p,new Embroidery.Line(1,4,3))==0,"Ignored click cannot be forged into line anchor");
            verify(t,Embroidery.acceptLine(p,new Embroidery.Line(0,4,3))==4,"Explicit fresh Shift line applies four actual cells immediately");
            verify(t,Embroidery.grid(work)[4]==3&&Embroidery.grid(work)[1]==3&&Embroidery.cooldownRemaining(p)>=40,"Atomic line charges entire proportional cooldown");
            verify(t,!Embroidery.accept(p,new Embroidery.Action(5,3,"")),"Cooldown after atomic line ignores new click");
            verify(t,Embroidery.accept(p,new Embroidery.Action(-1,0,"QA"))&&p.getMainHandItem().is(Core.item("tapestry")),"Finish is immediate, no stale paint packet can touch finished work");
            verify(t,!Embroidery.accept(p,new Embroidery.Action(5,3,"")),"Stale packet rejected after finish");
            setMode(t,p,GameType.CREATIVE);
            verify(t,Embroidery.availableColors(p,new ItemStack(Core.item("embroidery")))==0xffff,"Creative palette retains all sixteen colors");
            t.succeed();
        });
    }
    @GameTest public void actualPetSpawnSettingsAndDayNightGate(GameTestHelper t) {
        var registry=t.getLevel().registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME);
        var elisey=java.util.List.of(net.minecraft.world.level.biome.Biomes.PLAINS,net.minecraft.world.level.biome.Biomes.SUNFLOWER_PLAINS,net.minecraft.world.level.biome.Biomes.MEADOW,net.minecraft.world.level.biome.Biomes.FOREST,net.minecraft.world.level.biome.Biomes.FLOWER_FOREST,net.minecraft.world.level.biome.Biomes.BIRCH_FOREST);
        var puff=java.util.List.of(net.minecraft.world.level.biome.Biomes.PLAINS,net.minecraft.world.level.biome.Biomes.SUNFLOWER_PLAINS,net.minecraft.world.level.biome.Biomes.MEADOW,net.minecraft.world.level.biome.Biomes.FOREST,net.minecraft.world.level.biome.Biomes.FLOWER_FOREST,net.minecraft.world.level.biome.Biomes.BIRCH_FOREST,net.minecraft.world.level.biome.Biomes.TAIGA,net.minecraft.world.level.biome.Biomes.SAVANNA,net.minecraft.world.level.biome.Biomes.SNOWY_PLAINS);
        for(var biome:elisey){var list=registry.getOrThrow(biome).value().getMobSettings().getMobs(net.minecraft.world.entity.MobCategory.CREATURE).unwrap();verify(t,list.stream().filter(e->e.value().type()==Pets.ELISEY).count()==1&&list.stream().anyMatch(e->e.value().type()==Pets.ELISEY&&e.weight()==20&&e.value().minCount()==1&&e.value().maxCount()==3),"Actual registered Elisey group/weight: "+biome.location());}
        for(var biome:puff){var list=registry.getOrThrow(biome).value().getMobSettings().getMobs(net.minecraft.world.entity.MobCategory.CREATURE).unwrap();verify(t,list.stream().filter(e->e.value().type()==Pets.PUFF).count()==1&&list.stream().anyMatch(e->e.value().type()==Pets.PUFF&&e.weight()==12&&e.value().minCount()==2&&e.value().maxCount()==4),"Actual registered Chiikawa group/weight: "+biome.location());}
        for(var biome:java.util.List.of(net.minecraft.world.level.biome.Biomes.OCEAN,net.minecraft.world.level.biome.Biomes.NETHER_WASTES,net.minecraft.world.level.biome.Biomes.THE_END)){var list=registry.getOrThrow(biome).value().getMobSettings().getMobs(net.minecraft.world.entity.MobCategory.CREATURE).unwrap();verify(t,list.stream().noneMatch(e->e.value().type()==Pets.ELISEY||e.value().type()==Pets.PUFF),"No pets in unsupported biome "+biome.location());}
        var l=t.getLevel();var feet=t.absolutePos(new BlockPos(2,2,2));
        t.setBlock(2,1,2,Blocks.GRASS_BLOCK);t.setBlock(2,2,2,Blocks.AIR);t.setBlock(2,3,2,Blocks.AIR);
        long before=l.getDayTime();var reason=net.minecraft.world.entity.EntitySpawnReason.NATURAL;
        try{l.setDayTime(6000);verify(t,Pets.eliseySpawnRules(Pets.ELISEY,l,reason,feet,l.random),"Actual daytime predicate accepts naturally valid grass");
            l.setDayTime(18000);verify(t,Pets.eliseySpawnRules(Pets.ELISEY,l,reason,feet,l.random),"Night remains possible on safe natural substrate");
        }finally{l.setDayTime(before);}
        t.setBlock(2,1,2,Blocks.STONE);verify(t,!Pets.eliseySpawnRules(Pets.ELISEY,l,reason,feet,l.random),"Invalid substrate rejected regardless of time");
        verify(t,!Pets.villagePuffCandidate(l,feet.below()),"Solid occupied candidate cannot spawn village companion");
        t.succeed();
    }
    @GameTest public void actualMarketTradeUsesPersistedChartEndpoint(GameTestHelper t) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var p=t.makeMockServerPlayerInLevel();var copy=t.makeMockServerPlayerInLevel();
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Core.item("phone")));
        p.getInventory().setItem(1,new ItemStack(Core.item("money"),20));
        var dispatch=p.getServer().getCommands().getDispatcher();int cash=20;
        for(int choice:new int[]{1,-3}){
            verify(t,dispatch.execute("nadyabet "+choice+" 7",p.createCommandSourceStack())==1,"Actual user command reserves ticket");
            var a=Economy.get(p);verify(t,a.marketTicket&&a.marketBase>MarketPath.MIN&&a.marketBase<MarketPath.MAX&&a.stake==7&&Core.balance(p)==cash-7,"Actual seed and entry persisted, exact stake debited");
            var path=MarketPath.ticket(a.marketSeed,a.asset,a.marketBase);
            verify(t,path[0]==a.marketBase&&path[40]!=path[0]&&a.direction==Integer.signum(choice),"Exact 10-second price path with non-tie outcome and selected direction");
            boolean win=choice>0?path[40]>path[0]:path[40]<path[0];
            verify(t,MarketPath.won(a.marketSeed,a.asset,a.marketBase,a.direction)==win,"Ticket result agrees with chart endpoint");
            net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.COPY_FROM.invoker().copyFromPlayer(p,copy,false);
            var restored=Economy.get(copy);verify(t,restored.marketSeed==a.marketSeed&&restored.marketBase==a.marketBase&&restored.due==a.due&&restored.direction==a.direction,"Seed/entry/direction survive real player COPY_FROM");
            verify(t,Economy.settle(p,a)&&Core.balance(p)==cash-7+(win?14:0)&&Economy.get(p).stake==0,"Production settlement overload follows observed endpoint");
            cash=Core.balance(p);verify(t,!Economy.settle(p,a)&&Core.balance(p)==cash,"Stale market ticket never pays twice");
        }
        t.succeed();
    }
    @GameTest public void actualStandInputDedupAndBombActionsAreDistinct(GameTestHelper t) {
        var p=modePlayer(t,GameType.CREATIVE);var st=Stands.state(p);
        var at=net.minecraft.world.phys.Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(2,2,2)));p.setPos(at.x,at.y,at.z);
        p.addTag("ability2");p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(net.minecraft.world.item.Items.STONE,3));
        verify(t,!Stands.request(p,999)&&!p.getTags().contains(Stands.ON),"Unknown network input cannot affect stand");
        verify(t,Stands.request(p,StandGuide.SUMMON)&&!Stands.request(p,StandGuide.SUMMON)&&p.getTags().contains(Stands.ON),"Repeated same-tick summon packet cannot immediately dismiss");
        verify(t,Stands.request(p,StandGuide.INFO)&&Stands.remaining(p)==0,"Info is non-mutating");
        verify(t,Stands.request(p,StandGuide.USE)&&p.getMainHandItem().getCount()==3&&Stands.pendingBomb(p)!=null&&(Stands.statusFlags(p,2)&StandGuide.BOMB_ARMED)!=0,"Z marks only; real item count unchanged with authoritative armed flag");
        verify(t,!Stands.request(p,StandGuide.USE)&&p.getMainHandItem().getCount()==3,"Duplicate Z cannot detonate");
        verify(t,Stands.request(p,StandGuide.EXTRA)&&p.getMainHandItem().getCount()==2&&Stands.pendingBomb(p)==null&&Stands.remaining(p)>0,"X consumes one actual marked item exactly once");
        verify(t,!Stands.request(p,StandGuide.EXTRA)&&p.getMainHandItem().getCount()==2,"Same-tick repeat detonation rejected");
        t.succeed();
    }
    @GameTest public void actualStandTimeStopAndKingCrimsonProtectRealEntities(GameTestHelper t) {
        var p=modePlayer(t,GameType.SURVIVAL);var l=t.getLevel();
        var at=net.minecraft.world.phys.Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(2,2,2)));p.setPos(at.x,at.y,at.z);
        var victim=t.spawn(net.minecraft.world.entity.EntityType.COW,new BlockPos(3,2,2));p.addTag("ability0");p.addTag(Stands.ON);
        var st=Stands.state(p);var prior=victim.position();var velocity=new net.minecraft.world.phys.Vec3(.1,.2,.3);victim.setDeltaMovement(velocity);
        try{
            st.cast(p,"use");verify(t,Stands.frozen(victim)&&!Stands.frozen(p)&&Stands.remaining(p)>0,"Time stop captures actual nearby living entity, not owner");
            victim.setPos(prior.x+1,prior.y,prior.z);Stands.freezeEnd(l);
            verify(t,victim.position().distanceToSqr(prior)<.0001&&victim.getDeltaMovement().lengthSqr()==0,"Freeze locks actual position and velocity");
        }finally{var field=Stands.freezes.get(l);if(field!=null&&field.owner.equals(p.getUUID()))Stands.releaseFreeze(l,field);}
        verify(t,!Stands.frozen(victim)&&victim.getDeltaMovement().distanceToSqr(velocity)<.0001,"Time resumes and previous motion restores");
        p.removeTag("ability0");p.addTag("ability1");Stands.setCooldown(p,0);
        st.cast(p,"use");float hp=p.getHealth();
        verify(t,st.phase>0&&Stands.remaining(p)>0&&p.hasEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY),"King Crimson enters actual protective phase");
        verify(t,!p.hurtServer(l,p.damageSources().generic(),2)&&p.getHealth()==hp,"Actual damage hook protects player during phase");
        st.cast(p,"summon");verify(t,st.phase==0&&!p.getTags().contains(Stands.ON),"Dismiss stops protective phase");t.succeed();
    }
    @GameTest public void actualStandDoorAndPearlApplyEffectsOnlyAfterValidTarget(GameTestHelper t) {
        var p=modePlayer(t,GameType.SURVIVAL);var q=t.makeMockServerPlayerInLevel();var st=Stands.state(p);
        var at=net.minecraft.world.phys.Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(2,2,2)));p.setPos(at.x,at.y,at.z);
        var cow=t.spawn(net.minecraft.world.entity.EntityType.COW,new BlockPos(3,2,2));p.addTag("ability7");p.addTag(Stands.ON);
        verify(t,!st.doorPreview(p,q)&&Stands.remaining(p)==0,"Non-consenting player cannot be rewritten");
        verify(t,st.doorPreview(p,cow)&&!st.doorRule(p,"invalid")&&Stands.remaining(p)==0,"Actual target preview allows only valid rules");
        verify(t,st.doorRule(p,"slow")&&cow.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS)&&Stands.remaining(p)>0,"Rule applied to actual target and cooldown begins");
        p.removeTag("ability7");p.addTag("ability13");Stands.setCooldown(p,0);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(net.minecraft.world.item.Items.STONE));st.cast(p,"use");
        verify(t,Stands.remaining(p)==0,"Non-food cannot become Pearl Jam meal");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(net.minecraft.world.item.Items.APPLE));st.cast(p,"use");
        var meal=p.getMainHandItem();var data=meal.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        verify(t,meal.is(net.minecraft.world.item.Items.APPLE)&&data.getBooleanOr(Stands.PEARL,false)&&Stands.remaining(p)>0,"Actual apple converted to healing meal");
        verify(t,meal.get(net.minecraft.core.component.DataComponents.CONSUMABLE).onConsumeEffects().size()>=2,"Healing and side-effect components on real consumable");
        Stands.setCooldown(p,0);st.cast(p,"use");verify(t,Stands.remaining(p)==0,"Previously prepared meal cannot be repeatedly inflated");t.succeed();
    }

    @GameTest public void actualStandHarvestAndWonderOnlyAffectEligibleTargets(GameTestHelper t) {
        var p=modePlayer(t,GameType.SURVIVAL);var l=t.getLevel();var st=Stands.state(p);
        var at=net.minecraft.world.phys.Vec3.atBottomCenterOf(t.absolutePos(new BlockPos(2,2,2)));p.setPos(at.x,at.y,at.z);
        var money=new net.minecraft.world.entity.item.ItemEntity(l,at.x+1,at.y,at.z,new ItemStack(Core.item("money"),5));money.setNoPickUpDelay();l.addFreshEntity(money);
        p.addTag("ability12");st.automaticStand(p);
        verify(t,!money.isRemoved()&&Core.balance(p)==0&&Stands.remaining(p)==0,"Dismissed Harvest cannot collect actual drop");
        p.addTag(Stands.ON);st.automaticStand(p);
        verify(t,money.isRemoved()&&Core.balance(p)==5&&Stands.remaining(p)>0,"Active Harvest collects real stack once; actual currency credit");
        p.removeTag("ability12");p.addTag("ability14");Stands.setCooldown(p,0);
        var cow=t.spawn(net.minecraft.world.entity.EntityType.COW,new BlockPos(2,2,3));
        var zombie=t.spawn(net.minecraft.world.entity.EntityType.ZOMBIE,new BlockPos(3,2,2));
        float safe=cow.getHealth(),hp=zombie.getHealth();zombie.setTarget(p);
        st.automaticStand(p);
        verify(t,zombie.getHealth()<hp&&cow.getHealth()==safe&&Stands.remaining(p)>0,"Wonder of U damages real pursuer, leaves unrelated bystander untouched");
        t.succeed();
    }

    private static ItemStack signedBook(String author,int generation){
        var book=new ItemStack(net.minecraft.world.item.Items.WRITTEN_BOOK);
        book.set(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT,new net.minecraft.world.item.component.WrittenBookContent(
            net.minecraft.server.network.Filterable.passThrough("QA book"),author,generation,java.util.List.of(net.minecraft.server.network.Filterable.<Component>passThrough(Component.literal("QA content"))),true));
        return book;
    }
    @GameTest public void actualDinaHonorariumIsExactAndSignOnce(GameTestHelper t){
        verify(t,Economy.honorarium("dina_what")==500&&Economy.honorarium("DINA_WHAT")==500&&Economy.honorarium("dina_what_extra")==5&&Economy.honorarium("xdina_what")==5,"Exact authenticated username, case insensitive, no substring");
        var dina=modePlayer(t,GameType.SURVIVAL,"dina_what");var ordinary=modePlayer(t,GameType.SURVIVAL,"dina_what_copy");
        dina.getInventory().setItem(0,signedBook("dina_what",0));
        Economy.signed(dina,0);verify(t,Core.balance(dina)==500&&Economy.get(dina).books==1&&NadyaMod.done(dina,39),"Actual Dina signed book receives existing special 500 tier and achievement");
        Economy.signed(dina,0);verify(t,Core.balance(dina)==500&&Economy.get(dina).books==1,"Same credited signed book cannot pay twice");
        ordinary.getInventory().setItem(0,signedBook("dina_what",0));Economy.signed(ordinary,0);
        verify(t,Core.balance(ordinary)==0&&!NadyaMod.done(ordinary,39),"Spoofed author cannot grant special payment");
        ordinary.getInventory().setItem(0,signedBook(ordinary.getGameProfile().getName(),0));Economy.signed(ordinary,0);
        verify(t,Core.balance(ordinary)==5&&Economy.get(ordinary).books==1&&!NadyaMod.done(ordinary,39),"Ordinary signed book remains base five money");
        var paid=dina.getInventory().getItem(0).copy();ordinary.getInventory().setItem(0,paid);Economy.signed(ordinary,0);
        verify(t,Core.balance(ordinary)==5,"Transferred credited book cannot pay again");
        dina.getInventory().setItem(0,signedBook("dina_what",1));Economy.signed(dina,0);
        verify(t,Core.balance(dina)==500,"Existing copied book generation cannot pay as newly signed");
        dina.getInventory().setItem(0,signedBook("dina_what",0));Economy.signed(dina,0);
        verify(t,Core.balance(dina)==1000&&Economy.get(dina).books==2,"Separate valid signature still earns full fee, no artificial limit");
        t.succeed();
    }

    @GameTest public void actualVillageCompanionUsesOccupiedPoiAndNativeSpawn(GameTestHelper t){
        var l=t.getLevel();var poi=l.getPoiManager();
        var home=l.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.POINT_OF_INTEREST_TYPE).getOrThrow(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME);
        var poiPos=t.absolutePos(new BlockPos(1,2,1));var feet=t.absolutePos(new BlockPos(3,2,3));
        // Native occupied HOME point, not a fake biome flag; POI distance tracker updates in real ticks.
        var bed=Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING,net.minecraft.core.Direction.NORTH);
        l.setBlock(poiPos,bed.setValue(net.minecraft.world.level.block.BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD),2);
        l.setBlock(poiPos.south(),bed.setValue(net.minecraft.world.level.block.BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.FOOT),2);
        poi.add(poiPos,home);
        verify(t,poi.take(h->h.is(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME),(h,pos)->pos.equals(poiPos),poiPos,0).orElseThrow().equals(poiPos),"Real occupied HOME point reserved");
        t.setBlock(3,1,3,Blocks.GRASS_BLOCK);t.setBlock(3,2,3,Blocks.AIR);t.setBlock(3,3,3,Blocks.AIR);
        t.runAfterDelay(8,()->{
            try{
                verify(t,l.isVillage(feet)&&Pets.villagePuffCandidate(l,feet),"Native village distance tracker and safe loaded candidate");
                verify(t,Pets.tryVillagePuff(l,feet),"Actual village spawner creates a native Chiikawa");
                var spawned=l.getEntitiesOfClass(Pets.Puff.class,new net.minecraft.world.phys.AABB(feet).inflate(2),p->p.isAlive()&&!p.isTame());
                verify(t,spawned.size()==1,"One real new untamed village companion");
                for(var pet:spawned)pet.discard();
            }finally{poi.release(poiPos);poi.remove(poiPos);}
            t.succeed();
        });
    }
}
