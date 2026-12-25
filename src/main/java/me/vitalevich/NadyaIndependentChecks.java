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
        var level=t.getLevel();var server=level.getServer();
        var uuid=java.util.UUID.randomUUID();
        var profile=new com.mojang.authlib.GameProfile(uuid,"NadyaQA_"+uuid.toString().substring(0,8));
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

}
