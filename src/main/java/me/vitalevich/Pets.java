package me.vitalevich;

import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.biome.v1.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

public final class Pets {
    public static final EntityType<Elisey> ELISEY = register("elisey", Elisey::new, .9f, 1.4f);
    public static final EntityType<Puff> PUFF = register("puff", Puff::new, .6f, .7f);
    private static final Map<ServerPlayer, Cat> sleepers = new WeakHashMap<>();

    private static <T extends Animal> EntityType<T> register(String id, EntityType.EntityFactory<T> factory,
                                                              float width, float height) {
        var key = ResourceKey.create(Registries.ENTITY_TYPE, Core.id(id));
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
            EntityType.Builder.of(factory, MobCategory.CREATURE).sized(width, height)
                .noLootTable().clientTrackingRange(10).build(key));
    }

    public static void init() {
        FabricDefaultAttributeRegistry.register(ELISEY, Cow.createAttributes());
        FabricDefaultAttributeRegistry.register(PUFF, Cat.createAttributes());
        SpawnPlacements.register(ELISEY, SpawnPlacementTypes.ON_GROUND,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Pets::eliseySpawnRules);
        SpawnPlacements.register(PUFF, SpawnPlacementTypes.ON_GROUND,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Animal::checkAnimalSpawnRules);
        BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.PLAINS,Biomes.SUNFLOWER_PLAINS,Biomes.MEADOW,Biomes.FOREST,Biomes.FLOWER_FOREST,Biomes.BIRCH_FOREST),
            MobCategory.CREATURE, ELISEY, 20, 1, 3);
        BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.PLAINS,Biomes.SUNFLOWER_PLAINS,Biomes.FOREST,Biomes.FLOWER_FOREST,Biomes.BIRCH_FOREST,Biomes.TAIGA,Biomes.MEADOW,Biomes.SAVANNA,Biomes.SNOWY_PLAINS),
            MobCategory.CREATURE, PUFF, 12, 2, 4);
        ServerPlayerEvents.COPY_FROM.register((old, next, alive) -> {
            for (String tag : old.getTags()) if (tag.startsWith("nadya.pet.")) next.addTag(tag);
        });
        ServerTickEvents.END_WORLD_TICK.register(level -> {
            if(level.dimension()==Level.OVERWORLD&&level.getGameTime()%1200==0)spawnVillagePuff(level);
            for (ServerPlayer p : level.players()) {
                if (p.isSleeping()) sleep(p);
                else release(p);
                if (!p.isSpectator() && p.tickCount % 10 == 0) scan(p);
            }
        });
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register(
            (handler, server) -> release(handler.player));
    }

    static boolean eliseySpawnRules(EntityType<Elisey> type,ServerLevelAccessor level,EntitySpawnReason reason,BlockPos pos,RandomSource random){
        // Passive natural surface spawn in daylight AND darkness; ON_GROUND still enforces physical placement.
        return level.getBlockState(pos.below()).is(net.minecraft.tags.BlockTags.ANIMALS_SPAWNABLE_ON)
            &&level.getFluidState(pos).isEmpty()&&level.getFluidState(pos.above()).isEmpty();
    }
    /** Natural village companion, no forced chunk load or unbounded village search. */
    static boolean villagePuffCandidate(ServerLevel level,BlockPos feet){
        int cx=feet.getX()>>4,cz=feet.getZ()>>4;
        if(level.getChunkSource().getChunkNow(cx,cz)==null||!level.getWorldBorder().isWithinBounds(feet)||!level.isVillage(feet))return false;
        var floor=level.getBlockState(feet.below());
        boolean ground=floor.is(Blocks.GRASS_BLOCK)||floor.is(Blocks.DIRT_PATH)||floor.is(Blocks.COARSE_DIRT)||floor.is(Blocks.DIRT)||floor.is(Blocks.SAND)||floor.is(Blocks.GRAVEL)||floor.is(Blocks.SNOW_BLOCK);
        return ground&&(floor.is(Blocks.DIRT_PATH)||floor.isFaceSturdy(level,feet.below(),Direction.UP))&&level.getBlockState(feet).isAir()&&level.getBlockState(feet.above()).isAir();
    }
    private static void spawnVillagePuff(ServerLevel level){
        var players=level.players().stream().filter(p->p.isAlive()&&!p.isSpectator()&&level.isVillage(p.blockPosition())).toList();
        if(players.isEmpty())return;
        var p=players.get((int)Math.floorMod(level.getGameTime()/1200,players.size()));
        if(level.getEntitiesOfClass(Puff.class,p.getBoundingBox().inflate(48),c->c.isAlive()&&!c.isTame()).size()>=2)return;
        var random=level.getRandom();
        for(int i=0;i<4;i++){
            int dx=(random.nextBoolean()?1:-1)*(8+random.nextInt(17));
            int dz=(random.nextBoolean()?1:-1)*(8+random.nextInt(17));
            BlockPos horizontal=p.blockPosition().offset(dx,0,dz);
            if(level.getChunkSource().getChunkNow(horizontal.getX()>>4,horizontal.getZ()>>4)==null)continue;
            BlockPos feet=new BlockPos(horizontal.getX(),level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,horizontal.getX(),horizontal.getZ()),horizontal.getZ());
            if(tryVillagePuff(level,feet))return;
        }
    }

    /** Same native spawn pathway used by the bounded periodic village attempt. */
    static boolean tryVillagePuff(ServerLevel level,BlockPos feet){
        if(!villagePuffCandidate(level,feet))return false;
        var center=Vec3.atBottomCenterOf(feet);
        if(level.getEntitiesOfClass(Puff.class,new net.minecraft.world.phys.AABB(center,center).inflate(48),c->c.isAlive()&&!c.isTame()).size()>=2)return false;
        Puff puff=PUFF.create(level,EntitySpawnReason.NATURAL);
        if(puff==null)return false;
        puff.snapTo(feet,level.getRandom().nextFloat()*360,0);
        if(!level.noCollision(puff))return false;
        puff.finalizeSpawn(level,level.getCurrentDifficultyAt(feet),EntitySpawnReason.NATURAL,null);
        return level.addFreshEntity(puff);
    }

    public static final class Elisey extends Cow {
        public Elisey(EntityType<? extends Cow> type, Level level) { super(type, level); }
        @Override public Component getTypeName() { return Component.literal("Елисей Фембойчик"); }
        @Override public Cow getBreedOffspring(ServerLevel level, AgeableMob other) {
            return ELISEY.create(level, EntitySpawnReason.BREEDING);
        }
        @Override protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean recentlyHit) {
            super.dropCustomDeathLoot(level, source, recentlyHit);
            var needle=new net.minecraft.world.item.ItemStack(Core.item("needle"));
            net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,needle,t->t.putBoolean("nadya_elisey_needle",true));
            spawnAtLocation(level,needle);
            spawnAtLocation(level, Core.item("femboy"));

        }
    }

    // Original forest companion. Uses vanilla fish, taming, following and sitting.
    public static final class Puff extends Cat {
        public Puff(EntityType<? extends Cat> type, Level level) { super(type, level); }
        @Override public Component getTypeName() { return Component.literal("Пушок"); }
        @Override protected void registerGoals() {
            super.registerGoals();
            targetSelector.removeAllGoals(goal -> true);
        }
        @Override public void tame(Player player) {
            super.tame(player);
            if (player instanceof ServerPlayer p){collect(p,100);VisualGestures.emit(this,"tame");}
        }
        @Override public Cat getBreedOffspring(ServerLevel level, AgeableMob other) {
            Puff baby = PUFF.create(level, EntitySpawnReason.BREEDING);
            if (baby != null && isTame()) {
                baby.setOwnerReference(getOwnerReference());
                baby.setTame(true, true);
            }
            return baby;
        }
    }

    public static boolean grey(Cat cat) {
        return !(cat instanceof Puff) && cat.getVariant().is(Core.id("grey_tabby"));
    }

    public static boolean samoyed(Wolf wolf) {
        var variant = wolf.get(DataComponents.WOLF_VARIANT);
        return variant != null && variant.is(Core.id("samoyed"));
    }

    private static void collect(ServerPlayer p, int number) {
        if (!p.addTag("nadya.pet." + number)) return;
        Core.win(p, number);
        var tags = p.getTags();
        if (tags.contains("nadya.pet.100") && tags.contains("nadya.pet.101")
                && tags.contains("nadya.pet.102")) Core.win(p, 104);
    }

    private static void scan(ServerPlayer p) {
        if (p.tickCount % 40 == 0 && !p.getTags().contains("nadya.pet.golem")) {
            var built = p.getServer().getAdvancements().get(
                net.minecraft.resources.ResourceLocation.withDefaultNamespace("adventure/summon_iron_golem"));
            if (built != null && p.getAdvancements().getOrStartProgress(built).isDone()) {
                Core.win(p, 109);
                p.addTag("nadya.pet.golem");
            }
        }
        for (Mob mob : p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(12),
                m -> m.isAlive() && (m instanceof Elisey || m instanceof Puff ||
                    m instanceof IronGolem || m instanceof Cat || m instanceof Wolf))) {
            if (mob instanceof TamableAnimal pet && pet.isOwnedBy(p)) {
                if (mob instanceof Puff) collect(p, 100);
                else if (mob instanceof Wolf w && samoyed(w)) collect(p, 101);
                else if (mob instanceof Cat c && grey(c)) collect(p, 102);
            }
            if (mob instanceof Puff && p.hasLineOfSight(mob)) Core.win(p, 99);
            if (mob instanceof Elisey && p.hasLineOfSight(mob)) Core.win(p, 105);
            if (mob instanceof IronGolem && p.hasLineOfSight(mob)) Core.win(p, 108);
        }
    }

    private static void release(ServerPlayer p) {
        Cat cat = sleepers.remove(p);
        if (cat != null) cat.setLying(false);
    }

    private static void sleep(ServerPlayer p) {
        Direction head = p.getBedOrientation();
        Cat cat = sleepers.get(p);
        if (head == null || !p.isAlive()) { release(p); return; }
        if (cat != null && (!cat.isAlive() || cat.level() != p.level() ||
                cat.isOrderedToSit() || !cat.isOwnedBy(p) || cat.distanceToSqr(p) > 16)) {
            release(p);
            cat = null;
        }
        Vec3 belly = p.position().add(-head.getStepX() * .52, .26, -head.getStepZ() * .52);
        if (cat == null) {
            if (p.tickCount % 5 != 0) return;
            for (Cat candidate : p.level().getEntitiesOfClass(Cat.class, p.getBoundingBox().inflate(8),
                    c -> !(c instanceof Puff) && c.isAlive() && c.isOwnedBy(p) && !c.isOrderedToSit()
                        && !c.isPassenger() && !c.isLeashed() && c.hasLineOfSight(p))) {
                if (cat == null || grey(candidate)) cat = candidate;
            }
            if (cat == null || !p.level().noCollision(cat, cat.getBoundingBox().move(belly.subtract(cat.position())))) return;
            sleepers.put(p, cat);
        }
        cat.getNavigation().stop();
        cat.setDeltaMovement(Vec3.ZERO);
        cat.setPos(belly);
        cat.setLying(true);
        if (p.tickCount % 10 == 0) {
            Core.win(p, 103);
            if (grey(cat) && Drinks.cocoaActive(p)
                    && !p.level().getEntitiesOfClass(Wolf.class, p.getBoundingBox().inflate(8),
                        w -> w.isAlive() && w.isOwnedBy(p) && samoyed(w)).isEmpty()) Core.win(p, 110);
        }
    }
}

