package me.vitalevich.client.geo;

import java.util.Set;

/** No Minecraft or GeckoLib dependency: verify filename/state/authorization contract. */
public final class GeoAssetContractTest {
    private static void equal(Object expected, Object actual) {
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError(expected + " != " + actual);
    }
    public static void main(String[] args) {
        equal("wild_boar", GeoAssetContract.entityAsset("minecraft:goat", "Дикий кабан"));
        equal("wild_boar", GeoAssetContract.entityAsset("minecraft:pig", "Дикий кабан"));
        equal(null, GeoAssetContract.entityAsset("minecraft:villager", "Дикий кабан"));
        equal(null, GeoAssetContract.entityAsset("minecraft:goat", ""));
        equal("karalyunets", GeoAssetContract.entityAsset("minecraft:villager", "Каралюнец"));
        equal("teiku_barista", GeoAssetContract.entityAsset("minecraft:villager", "Бариста Тейку"));
        equal("dodo_cashier", GeoAssetContract.entityAsset("minecraft:villager", "Кассир Додо"));
        equal("club_mishel", GeoAssetContract.entityAsset("minecraft:villager", "Мишель"));
        equal("club_igor", GeoAssetContract.entityAsset("minecraft:villager", "Игорь"));
        equal("club_leonid", GeoAssetContract.entityAsset("minecraft:villager", "Леонид"));
        equal("papa", GeoAssetContract.entityAsset("minecraft:villager", "Папа"));
        equal(null, GeoAssetContract.entityAsset("minecraft:villager", "Папа "));
        equal("elisey", GeoAssetContract.entityAsset("nadyamod:elisey", "other"));
        equal("puff", GeoAssetContract.entityAsset("nadyamod:puff", ""));
        equal("mge_heavy", GeoAssetContract.entityAsset("minecraft:iron_golem", ""));
        equal(null, GeoAssetContract.entityAsset("minecraft:cat", "Пушок"));
        equal("the_world", GeoAssetContract.standAsset(0));
        equal("wonder_of_u", GeoAssetContract.standAsset(14));
        equal(null, GeoAssetContract.standAsset(-1)); equal(null, GeoAssetContract.standAsset(15));
        equal(15, Set.copyOf(GeoAssetContract.STANDS).size());
        equal("nadyamod:geckolib/models/entity/wild_boar.geo.json", GeoAssetContract.modelFile("wild_boar"));
        equal("nadyamod:geckolib/animations/entity/wild_boar.animation.json", GeoAssetContract.animationFile("wild_boar"));
        equal("nadyamod:textures/entity/wild_boar.png", GeoAssetContract.textureFile("wild_boar"));
        equal("animation.wild_boar.ram_telegraph", GeoAssetContract.animationKey("wild_boar", "ram_telegraph"));
        equal("summon", GeoAssetContract.action(1)); equal("use", GeoAssetContract.action(2));
        equal("extra", GeoAssetContract.action(3)); equal("dismiss", GeoAssetContract.action(4));
        equal("idle", GeoAssetContract.action(0)); equal(null, GeoAssetContract.action(5));
        equal(false, GeoAssetContract.ready(true,true,false,true));
        equal(false, GeoAssetContract.ready(false,true,true,true));
        equal(false, GeoAssetContract.ready(true,false,true,true));
        equal(false, GeoAssetContract.ready(true,true,true,false));
        equal(true, GeoAssetContract.ready(true,true,true,true));
        equal("hurt", GeoAssetContract.chooseState("elisey", "hurt", Set.of("idle","hurt")));
        equal("idle", GeoAssetContract.chooseState("elisey", "hurt", Set.of("idle")));
        equal("idle", GeoAssetContract.chooseState("elisey", "ram", Set.of("idle","ram")));
        equal(null, GeoAssetContract.chooseState("elisey", "walk", Set.of("walk")));
        System.out.println("PASS: Geo asset contract, fallback and stand action mapping");
    }
}
