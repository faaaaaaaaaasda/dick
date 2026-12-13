package net.negativesmp.core.origin;

import java.util.*;
import java.util.regex.Pattern;

/** Rules for crafting content: consistent ids, one drop-only/crafted item per Origin/boss/enchant, valid recipes, fair rewards. */
public final class ContentValidator {
    public static final Set<String> KINDS = Set.of("MATERIAL", "BOSS_CORE", "FRAGMENT", "CRYSTAL", "RUNE", "TOME", "POTION", "WEAPON", "ARMOR");
    public static final Set<String> COUNTERS = Set.of("kills", "streak_max", "casts", "boss_damage", "boss_kills", "crafts", "coins_earned", "playtime_min",
        "tournaments_joined", "tournament_wins", "arena_kills", "upgrades", "enchants", "mana_max", "abilities_unlocked");
    public static final Set<String> MULTIPLIERS = Set.of("coins", "shards", "quest", "daily", "bounty", "boss_loot");
    public static final Set<String> SLOTS = Set.of("HEAD", "CHEST", "LEGS", "FEET");
    public static final Set<String> ENCHANT_TARGETS = Set.of("WEAPON", "ARMOR", "BOOTS", "CHESTPLATE");
    private static final Pattern ID = Pattern.compile("^[a-z][a-z0-9_]*$");
    private static final Pattern COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$");
    private static final Pattern VANILLA = Pattern.compile("^[A-Z][A-Z0-9_]*$");

    private ContentValidator() {}

    public static List<String> validate(Content c, List<OriginDef> origins, List<BossDef> bosses) {
        List<String> pr = new ArrayList<>();
        Set<String> originIds = new HashSet<>(), bossIds = new HashSet<>(), itemIds = new HashSet<>(), names = new HashSet<>();
        for (OriginDef o : origins) originIds.add(o.id());
        for (BossDef b : bosses) bossIds.add(b.id());
        Set<String> enchantIds = new HashSet<>(), setIds = new HashSet<>();

        for (Content.Enchant e : c.enchants()) {
            String p = "enchant '" + e.id() + "'";
            if (!enchantIds.add(e.id())) pr.add(p + ": duplicate id");
            if (!ENCHANT_TARGETS.contains(e.target())) pr.add(p + ": target must be one of " + new TreeSet<>(ENCHANT_TARGETS));
            if (e.maxLevel() < 1 || e.maxLevel() > 3) pr.add(p + ": maxLevel must be 1 to 3");
            if (e.perLevel() < 0.01 || e.perLevel() > 3) pr.add(p + ": perLevel must be between 0.01 and 3");
            if (e.desc().length() < 10) pr.add(p + ": description is too short");
        }
        for (Content.ArmorSet s : c.sets()) {
            String p = "set '" + s.id() + "'";
            if (!setIds.add(s.id())) pr.add(p + ": duplicate id");
            if (s.bonus().isEmpty()) pr.add(p + ": needs a set bonus");
            int i = 0;
            for (EffectSpec e : s.bonus()) {
                EffectRegistry.validate(e, p + ".bonus[" + i++ + "]", pr);
                if (!e.type().equals("P_ATTR")) pr.add(p + ": set bonuses must be P_ATTR attribute changes");
            }
        }

        Map<String, Integer> coreByBoss = new HashMap<>(), fragByOrigin = new HashMap<>(), runeByOrigin = new HashMap<>(), tomeByEnchant = new HashMap<>();
        Map<String, Set<String>> slotsBySet = new HashMap<>();
        for (Content.Item it : c.items()) {
            String p = "item '" + it.id() + "'";
            if (!ID.matcher(it.id()).matches()) pr.add(p + ": id must be lowercase letters, digits and underscores");
            if (!itemIds.add(it.id())) pr.add(p + ": duplicate id");
            if (!names.add(it.name().toLowerCase(Locale.ROOT))) pr.add(p + ": duplicate name");
            if (!COLOR.matcher(it.color()).matches()) pr.add(p + ": color must look like #RRGGBB");
            if (it.desc().length() < 20) pr.add(p + ": description is too short");
            if (!KINDS.contains(it.kind())) { pr.add(p + ": kind must be one of " + new TreeSet<>(KINDS)); continue; }
            switch (it.kind()) {
                case "BOSS_CORE" -> { if (!bossIds.contains(it.str("boss"))) pr.add(p + ": boss '" + it.str("boss") + "' does not exist"); else coreByBoss.merge(it.str("boss"), 1, Integer::sum); }
                case "FRAGMENT" -> { if (!originIds.contains(it.str("origin"))) pr.add(p + ": origin does not exist"); else fragByOrigin.merge(it.str("origin"), 1, Integer::sum); }
                case "RUNE" -> { if (!originIds.contains(it.str("origin"))) pr.add(p + ": origin does not exist"); else runeByOrigin.merge(it.str("origin"), 1, Integer::sum); }
                case "TOME" -> { if (!enchantIds.contains(it.str("enchant"))) pr.add(p + ": enchant does not exist"); else tomeByEnchant.merge(it.str("enchant"), 1, Integer::sum); }
                case "POTION" -> {
                    List<StatusSpec> fx = it.effects();
                    if (fx.isEmpty() || fx.size() > 3) pr.add(p + ": potions need 1 to 3 effects");
                    for (StatusSpec s : fx) {
                        if (!EffectRegistry.STATUSES.contains(s.effect())) pr.add(p + ": unknown status '" + s.effect() + "'");
                        if (s.amp() < 0 || s.amp() > 3) pr.add(p + ": amp must be 0 to 3");
                        if (s.dur() < 1 || s.dur() > 120) pr.add(p + ": duration must be 1 to 120 seconds");
                    }
                }
                case "WEAPON" -> {
                    if (it.num("damage") < 5 || it.num("damage") > 10) pr.add(p + ": damage must be between 5 and 10");
                    if (it.num("speed") < 0.8 || it.num("speed") > 2) pr.add(p + ": speed must be between 0.8 and 2");
                    if (it.num("damage") * it.num("speed") > 14) pr.add(p + ": damage x speed is above 14");
                }
                case "ARMOR" -> {
                    if (!setIds.contains(it.str("set"))) pr.add(p + ": set does not exist");
                    if (!SLOTS.contains(it.str("slot"))) pr.add(p + ": slot must be one of " + new TreeSet<>(SLOTS));
                    else slotsBySet.computeIfAbsent(it.str("set"), k -> new HashSet<>()).add(it.str("slot"));
                    if (it.num("armor") < 0 || it.num("armor") > 8) pr.add(p + ": armor must be 0 to 8");
                    if (it.num("toughness") < 0 || it.num("toughness") > 4) pr.add(p + ": toughness must be 0 to 4");
                    if (it.num("health") < 0 || it.num("health") > 4) pr.add(p + ": health must be 0 to 4");
                    if (it.num("speed") < 0 || it.num("speed") > 0.05) pr.add(p + ": speed must be 0 to 0.05");
                }
                default -> { }
            }
        }
        for (String b : bossIds) if (coreByBoss.getOrDefault(b, 0) != 1) pr.add("boss '" + b + "' needs exactly one core item");
        for (String o : originIds) {
            if (fragByOrigin.getOrDefault(o, 0) != 1) pr.add("origin '" + o + "' needs exactly one fragment item");
            if (runeByOrigin.getOrDefault(o, 0) != 1) pr.add("origin '" + o + "' needs exactly one rune item");
        }
        for (String e : enchantIds) if (tomeByEnchant.getOrDefault(e, 0) != 1) pr.add("enchant '" + e + "' needs exactly one tome item");
        for (String s : setIds) if (!slotsBySet.getOrDefault(s, Set.of()).equals(SLOTS)) pr.add("set '" + s + "' needs one piece for each of " + new TreeSet<>(SLOTS));

        Set<String> recipeIds = new HashSet<>(), sigs = new HashSet<>(), crafted = new HashSet<>();
        for (Content.Recipe r : c.recipes()) {
            String p = "recipe '" + r.id() + "'";
            if (!recipeIds.add(r.id())) pr.add(p + ": duplicate id");
            if (!itemIds.contains(r.output())) pr.add(p + ": output item '" + r.output() + "' does not exist");
            crafted.add(r.output());
            if (r.count() < 1 || r.count() > 8) pr.add(p + ": count must be 1 to 8");
            List<String> used = new ArrayList<>();
            if (r.type().equals("SHAPED")) {
                if (r.pattern().isEmpty() || r.pattern().size() > 3) pr.add(p + ": pattern needs 1 to 3 rows");
                int w = r.pattern().isEmpty() ? 0 : r.pattern().get(0).length();
                Set<Character> chars = new HashSet<>();
                for (String row : r.pattern()) {
                    if (row.length() < 1 || row.length() > 3 || row.length() != w) pr.add(p + ": every row must be 1 to 3 characters and the same width");
                    for (char ch : row.toCharArray()) if (ch != ' ') chars.add(ch);
                }
                for (char ch : chars) if (!r.key().containsKey(String.valueOf(ch))) pr.add(p + ": pattern uses '" + ch + "' but key has no entry for it");
                for (String k : r.key().keySet()) if (k.length() != 1 || !chars.contains(k.charAt(0))) pr.add(p + ": key '" + k + "' is not used in the pattern");
                for (String row : r.pattern()) for (char ch : row.toCharArray()) if (ch != ' ' && r.key().containsKey(String.valueOf(ch))) used.add(r.key().get(String.valueOf(ch)));
                sigs.add("S" + r.pattern() + new TreeMap<>(r.key()));
            } else if (r.type().equals("SHAPELESS")) {
                if (r.ingredients().isEmpty() || r.ingredients().size() > 9) pr.add(p + ": shapeless recipes need 1 to 9 ingredients");
                used.addAll(r.ingredients());
                List<String> sorted = new ArrayList<>(r.ingredients());
                Collections.sort(sorted);
                if (!sigs.add("L" + sorted)) pr.add(p + ": same ingredients as another shapeless recipe");
            } else pr.add(p + ": type must be SHAPED or SHAPELESS");
            for (String ing : used) {
                if (ing.startsWith("item:")) {
                    if (!itemIds.contains(ing.substring(5))) pr.add(p + ": ingredient '" + ing + "' is not a known item");
                    if (ing.substring(5).equals(r.output())) pr.add(p + ": an item cannot be an ingredient of itself");
                } else if (!VANILLA.matcher(ing).matches()) pr.add(p + ": ingredient '" + ing + "' must be an item:<id> or a vanilla material name like DIAMOND");
            }
        }
        for (Content.Item it : c.items()) {
            boolean must = List.of("CRYSTAL", "RUNE", "TOME", "POTION", "WEAPON", "ARMOR").contains(it.kind()) || it.id().equals("abyssal_ingot");
            boolean dropOnly = List.of("BOSS_CORE", "FRAGMENT").contains(it.kind()) || it.id().equals("negative_shard");
            if (must && !crafted.contains(it.id())) pr.add("item '" + it.id() + "' has no recipe");
            if (dropOnly && crafted.contains(it.id())) pr.add("item '" + it.id() + "' is drop-only and must not have a recipe");
        }

        Set<String> qids = new HashSet<>();
        int daily = 0, weekly = 0;
        for (Content.Quest q : c.quests()) {
            String p = "quest '" + q.id() + "'";
            if (!qids.add(q.id())) pr.add(p + ": duplicate id");
            if (!COUNTERS.contains(q.counter())) pr.add(p + ": unknown counter '" + q.counter() + "'");
            if (q.target() < 1) pr.add(p + ": target must be at least 1");
            boolean d = q.period().equals("DAILY");
            if (d) daily++; else if (q.period().equals("WEEKLY")) weekly++; else pr.add(p + ": period must be DAILY or WEEKLY");
            if (q.coins() < 0 || q.coins() > (d ? 300 : 1500)) pr.add(p + ": coins must be 0 to " + (d ? 300 : 1500) + " for a " + q.period().toLowerCase(Locale.ROOT) + " quest");
            if (q.shards() < 0 || q.shards() > 6) pr.add(p + ": shards must be 0 to 6");
        }
        if (daily < 8) pr.add("need at least 8 daily quests (has " + daily + ")");
        if (weekly < 6) pr.add("need at least 6 weekly quests (has " + weekly + ")");
        Set<String> aids = new HashSet<>(), anames = new HashSet<>();
        for (Content.Achievement a : c.achievements()) {
            String p = "achievement '" + a.id() + "'";
            if (!aids.add(a.id())) pr.add(p + ": duplicate id");
            if (!anames.add(a.name().toLowerCase(Locale.ROOT))) pr.add(p + ": duplicate name");
            if (!COUNTERS.contains(a.counter())) pr.add(p + ": unknown counter '" + a.counter() + "'");
            if (a.target() < 1) pr.add(p + ": target must be at least 1");
            if (a.coins() < 0 || a.coins() > 1500 || a.shards() < 0 || a.shards() > 10) pr.add(p + ": rewards are out of range (coins 0-1500, shards 0-10)");
        }
        if (c.achievements().size() < 12) pr.add("need at least 12 achievements");
        Set<String> eids = new HashSet<>();
        for (Content.Event e : c.events()) {
            String p = "event '" + e.id() + "'";
            if (!eids.add(e.id())) pr.add(p + ": duplicate id");
            if (e.minutes() < 10 || e.minutes() > 120) pr.add(p + ": minutes must be 10 to 120");
            if (e.multipliers().isEmpty() && !e.spawnBoss()) pr.add(p + ": does nothing");
            for (Map.Entry<String, Double> m : e.multipliers().entrySet()) {
                if (!MULTIPLIERS.contains(m.getKey())) pr.add(p + ": unknown multiplier '" + m.getKey() + "'");
                if (m.getValue() < 1.0 || m.getValue() > 3.0) pr.add(p + ": multiplier " + m.getKey() + " must be 1 to 3");
            }
        }
        if (c.events().size() < 4) pr.add("need at least 4 server events");
        return pr;
    }
}
