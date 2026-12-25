package me.vitalevich;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;

import static me.vitalevich.Core.*;

public final class Gallery {
    private static final String[] DISCS = {
        "judas","bad_romance","say_so","red","blood","night","dream","giraffes"
    };
    private static final java.util.Map<net.minecraft.world.item.Item,Integer> indices = new java.util.IdentityHashMap<>();
    private static final String TRACK = "nadya_heard_";
    private static final String ART = "nadya_hung_";
    private static final String OWN = "nadya_owned_";
    private static final String VARIANT = "nadya_photo_variant";
    private static final String BOAR_PHOTO = "nadya_boar_photo";
    private static final int RANGE = 32;

    // Vanilla inserts the record after UseBlockCallback. Confirm the actual song next tick.
    private record Insertion(ServerLevel level, BlockPos pos, UUID player, int disc) {}
    private static final List<Insertion> pending = new ArrayList<>();

    public static void init() {
        for (int i=0;i<DISCS.length;i++) indices.put(item("record_"+DISCS[i]),i);
        LootTableEvents.MODIFY.register((key, table, source, registries) -> {
            if (BuiltInLootTables.NETHER_BRIDGE.equals(key)) {
                table.withPool(LootPool.lootPool()
                    .when(LootItemRandomChanceCondition.randomChance(.20F))
                    .add(LootItem.lootTableItem(item("record_judas"))));
            }
        });

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (player.isSpectator()) return InteractionResult.PASS;
            ItemStack stack = player.getItemInHand(hand);
            BlockPos wall = hit.getBlockPos();
            if (level instanceof ServerLevel l && player instanceof ServerPlayer p &&
                    l.getBlockEntity(wall) instanceof JukeboxBlockEntity box && box.getTheItem().isEmpty()) {
                int disc = index(stack);
                if (disc >= 0 && !p.isSecondaryUseActive() && l.mayInteract(p, wall))
                    pending.add(new Insertion(l, wall.immutable(), p.getUUID(), disc));
                return InteractionResult.PASS;
            }
            boolean special = stack.is(item("femboy"));
            if (!special && !stack.is(item("photo"))) return InteractionResult.PASS;
            var side = hit.getDirection();
            if (!side.getAxis().isHorizontal()) return InteractionResult.PASS;
            if (!(player instanceof ServerPlayer p) || !(level instanceof ServerLevel l))
                return InteractionResult.SUCCESS;
            BlockPos target = wall.relative(side);
            if (!l.mayInteract(p,wall) || !l.mayInteract(p,target) ||
                    !p.mayUseItemAt(target,side,stack) || !l.getWorldBorder().isWithinBounds(target))
                return InteractionResult.FAIL;
            String name = special ? "femboy" : variant(p,stack);
            var key = ResourceKey.create(Registries.PAINTING_VARIANT,id(name));
            var variant = l.registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT).get(key);
            if (variant.isEmpty()) return InteractionResult.FAIL;
            Painting painting = new Painting(l,target,side,variant.get());
            if (!painting.survives() || !l.addFreshEntity(painting)) return InteractionResult.FAIL;
            painting.playPlacementSound();
            l.gameEvent(p,GameEvent.ENTITY_PLACE,target);
            acquired(p,name,stack);
            stack.consume(1,p);
            p.addTag(ART + name);
            if (special) win(p,107);
            win(p,163);
            if (collected(p,"femboy") && allPhotos(p)) win(p,164);
            return InteractionResult.SUCCESS;
        });

        ServerLifecycleEvents.SERVER_STOPPED.register(server -> pending.clear());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (Insertion use : pending) {
                var p = server.getPlayerList().getPlayer(use.player);
                if (p == null || !use.level.hasChunkAt(use.pos) ||
                        !(use.level.getBlockEntity(use.pos) instanceof JukeboxBlockEntity box) ||
                        !box.getSongPlayer().isPlaying() || index(box.getTheItem()) != use.disc) continue;
                collect(p,use.disc);
                win(p,157);
                if (use.disc == 7 && use.level.isThundering()) win(p,168);
            }
            pending.clear();
            if (server.getTickCount()%10 != 0) return;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.isSpectator()) continue;
                var inv = p.getInventory();
                for (int i=0;i<inv.getContainerSize();i++) {
                    ItemStack stack = inv.getItem(i);
                    int disc = index(stack);
                    if (disc >= 0) collect(p,disc);
                    if(stack.is(item("photo")))acquired(p,variant(p,stack),stack);
                    else if(stack.is(item("femboy")))acquired(p,"femboy",stack);
                }
            }
        });

        EntitySleepEvents.START_SLEEPING.register((entity, pos) -> {
            if (entity instanceof ServerPlayer p) {
                int playing = nearby(p);
                if ((playing & (1<<5)) != 0) win(p,165);
                if ((playing & (1<<6)) != 0) win(p,166);
            }
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damage) -> {
            if (!(entity.level() instanceof ServerLevel l)) return;
            if (entity instanceof Pets.Elisey && l.random.nextFloat() < .10F &&
                    l.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DOMOBLOOT))
                entity.spawnAtLocation(l,item("record_red"));
            var attacker = damage.getEntity();
            if (attacker == null) return;
            if (entity instanceof ServerPlayer p && attacker.getTags().contains("nadya_karalyunets")
                    && (nearby(p) & 2) != 0) win(p,167);
            if (entity.getTags().contains("nadya_karalyunets") && attacker.getTags().contains("nadya_papa"))
                for (var witness : l.players())
                    if (!witness.isSpectator() && witness.distanceTo(attacker)<=RANGE &&
                            (nearby(witness) & 1) != 0) win(witness,179);
        });
    }

    private static boolean collected(ServerPlayer p,String name){return p.getTags().contains(OWN+name)||p.getTags().contains(ART+name);}
    private static boolean allPhotos(ServerPlayer p) {
        for (int i=1;i<=5;i++) if (!collected(p,"photo_"+i)) return false;
        return true;
    }

    // Generic photo drops roll without repeats until the gallery is complete.
    static String photo(ServerPlayer p) {
        return choosePhoto(p.getTags(),p.getRandom().nextInt(5));
    }
    static String choosePhoto(Set<String> tags,int start) {
        start=Math.floorMod(start,5);
        for (int i=0;i<5;i++) {
            String name = "photo_"+(1+(start+i)%5);
            if (!tags.contains(ART+name)&&!tags.contains(OWN+name)) return name;
        }
        return "photo_"+(start+1);
    }

    public static ItemStack photoDrop(ServerPlayer owner,ServerLevel level){
        ItemStack stack=new ItemStack(item("photo"));
        String name=owner==null?"photo_"+(1+level.random.nextInt(5)):photo(owner);
        setVariant(stack,name,true);
        return stack;
    }
    private static boolean validPhoto(String name){return name.matches("photo_[1-5]");}
    private static void setVariant(ItemStack stack,String name,boolean fromBoar){
        CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->{tag.putString(VARIANT,name);if(fromBoar)tag.putBoolean(BOAR_PHOTO,true);});
        stack.set(DataComponents.CUSTOM_NAME,Component.literal("Фотография №"+name.substring(6)));
    }
    private static String variant(ServerPlayer p,ItemStack stack){
        String name=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getStringOr(VARIANT,"");
        if(validPhoto(name))return name;
        name=photo(p);setVariant(stack,name,false);return name;
    }
    private static void acquired(ServerPlayer p,String name,ItemStack stack){
        p.addTag(OWN+name);
        if(stack.is(item("photo"))&&stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getBooleanOr(BOAR_PHOTO,false))win(p,73);
        if(collected(p,"femboy")&&allPhotos(p))win(p,164);
    }

    private static int index(ItemStack stack) {
        return stack.isEmpty() ? -1 : indices.getOrDefault(stack.getItem(),-1);
    }

    private static void collect(ServerPlayer p,int disc) {
        if (!p.addTag(TRACK+disc)) return;
        win(p,156);
        Set<String> tags = p.getTags();
        if (tags.contains(TRACK+(disc^1))) win(p,158+disc/2);
        for (int i=0;i<DISCS.length;i++) if (!tags.contains(TRACK+i)) return;
        win(p,162);
    }

    // Only on sleep/death events. Includes jukeboxes loaded from disk or filled by hoppers.
    private static int nearby(ServerPlayer p) {
        int mask=0;
        var level = p.level();
        int cx=p.chunkPosition().x, cz=p.chunkPosition().z;
        for (int x=cx-2;x<=cx+2;x++) for (int z=cz-2;z<=cz+2;z++) {
            var chunk = level.getChunkSource().getChunkNow(x,z);
            if (chunk==null) continue;
            for (var be : chunk.getBlockEntities().values()) {
                if (be instanceof JukeboxBlockEntity box && !box.isRemoved() &&
                        box.getBlockPos().closerToCenterThan(p.position(),RANGE) && box.getSongPlayer().isPlaying()) {
                    int i=index(box.getTheItem());
                    if (i>=0) mask |= 1<<i;
                }
            }
        }
        return mask;
    }
}

