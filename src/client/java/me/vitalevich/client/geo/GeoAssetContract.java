package me.vitalevich.client.geo;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Stable author-facing asset IDs. No Minecraft state, rendering, or network dependency. */
public final class GeoAssetContract {
    private GeoAssetContract() {}
    public static final List<String> STANDS = List.of("the_world", "king_crimson", "killer_queen", "bites_the_dust",
        "crazy_diamond", "gold_experience", "the_hand", "heavens_door", "made_in_heaven", "sticky_fingers",
        "moody_blues", "paisley_park", "harvest", "pearl_jam", "wonder_of_u");
    // Merchants and the three club members deliberately keep the original
    // vanilla villager renderer/geometry, even when old custom art is installed.
    private static final Map<String,String> VILLAGERS = Map.of(
        "Каралюнец", "karalyunets", "Папа", "papa");
    private static final Set<String> STAND_STATES = Set.of("idle", "summon", "use", "extra", "dismiss");
    private static final Set<String> NPC_STATES = Set.of("idle", "walk", "talk");
    private static final Map<String,Set<String>> SPECIAL = Map.of(
        "wild_boar", Set.of("idle", "walk", "run", "ram_telegraph", "ram", "stunned", "wake", "hurt", "death"),
        "karalyunets", Set.of("idle", "walk", "chat_cast", "hurt", "death"),
        "elisey", Set.of("idle", "walk", "hurt", "death"),
        "puff", Set.of("idle", "walk", "sit", "tame", "hurt", "death"),
        "papa", Set.of("idle", "walk", "talk", "grow", "attack", "shrink"),
        "mge_heavy", Set.of("idle", "walk", "attack", "hurt", "death"));
    public static String entityAsset(String type, String customName) {
        return switch(type) {
            case "nadyamod:elisey" -> "elisey";
            case "nadyamod:puff" -> "puff";
            case "minecraft:iron_golem" -> "mge_heavy";
            case "minecraft:villager" -> customName == null ? null : VILLAGERS.get(customName);
            case "minecraft:goat", "minecraft:pig" -> "Дикий кабан".equals(customName) ? "wild_boar" : null;
            default -> null;
        };
    }
    public static Set<String> states(String id) { return STANDS.contains(id) ? STAND_STATES : SPECIAL.getOrDefault(id, NPC_STATES); }
    public static String standAsset(int i) { return i >= 0 && i < STANDS.size() ? STANDS.get(i) : null; }
    public static String action(int action) { return switch(action) { case 0 -> "idle"; case 1 -> "summon"; case 2 -> "use";
        case 3 -> "extra"; case 4 -> "dismiss"; default -> null; }; }
    public static String modelFile(String id) { return "nadyamod:geckolib/models/entity/" + id + ".geo.json"; }
    public static String animationFile(String id) { return "nadyamod:geckolib/animations/entity/" + id + ".animation.json"; }
    public static String textureFile(String id) { return "nadyamod:textures/entity/" + id + ".png"; }
    public static String animationKey(String id,String state) { return "animation." + id + "." + state; }
    public static boolean ready(boolean model, boolean animationFile, boolean idle, boolean texture) {
        return model && animationFile && idle && texture;
    }
    public static String chooseState(String id, String desired, Set<String> found) {
        if (!found.contains("idle")) return null;
        return desired != null && states(id).contains(desired) && found.contains(desired) ? desired : "idle";
    }
    public static boolean acceptsGesture(String state) {
        return Set.of("stunned","wake","ram_telegraph","ram","chat_cast","grow","attack","shrink","talk","tame").contains(state);
    }
    public static boolean looping(String state) { return switch(state) {
        case "idle", "walk", "run", "sit", "stunned" -> true; default -> false;
    }; }
}
