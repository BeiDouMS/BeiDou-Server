package org.gms.server.setitem;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

import java.util.Map;

/**
 * tiers_json 解析器 — s9 精简版（2026-11-18）。
 *
 * <p>只解析 DB `xy_set_item.tiers_json`（s9 以 DB 为唯一权威，不读 WZ），
 * 战斗属性 key 用字符串原样保留（s9 无 combat.stat.CombatStatType 枚举）。
 * 数据契约：{"schemaVersion":2,"tiers":[{"count":N,"enabled":bool,"stats":{键:值},
 * "statsPercent":{...},"combatStats":{...},"skills":[...],"activeSkills":[...],"skillMods":[...]}]}
 */
public final class SetTiersV2Parser {
    private SetTiersV2Parser() { }

    public static void applyTiersJson(SetDefinition def, String tiersJson) {
        if (tiersJson == null || tiersJson.isBlank()) return;
        String trimmed = tiersJson.trim();
        JSONObject root = JSONObject.parseObject(trimmed);
        JSONArray tiers = root != null ? root.getJSONArray("tiers") : null;
        if (tiers == null) return;
        for (int i = 0; i < tiers.size(); i++) {
            JSONObject tier = tiers.getJSONObject(i);
            if (tier == null) continue;
            int count = tier.getIntValue("count");
            if (count <= 0) continue;
            SetBonus bonus = parseTierObject(tier);
            bonus.requiredCount = count;
            def.tiers.put(count, bonus);
            PetRide.readTier(def, count, tier);
        }
    }

    public static SetBonus parseTierObject(JSONObject tier) {
        SetBonus bonus = new SetBonus();
        if (tier.containsKey("enabled")) bonus.tierEnabled = tier.getBooleanValue("enabled");

        JSONObject stats = tier.getJSONObject("stats");
        if (stats != null) {
            bonus.str = stats.getIntValue("str");
            bonus.dex = stats.getIntValue("dex");
            bonus.int_ = stats.getIntValue("int");
            bonus.luk = stats.getIntValue("luk");
            bonus.pad = stats.getIntValue("pad");
            bonus.mad = stats.getIntValue("mad");
            bonus.pdd = stats.getIntValue("pdd");
            bonus.mdd = stats.getIntValue("mdd");
            bonus.acc = stats.getIntValue("acc");
            bonus.eva = stats.getIntValue("eva");
            bonus.mhp = stats.getIntValue("mhp");
            bonus.mmp = stats.getIntValue("mmp");
            bonus.speed = stats.getIntValue("speed");
            bonus.jump = stats.getIntValue("jump");
            int allStat = stats.getIntValue("allStat");
            if (allStat > 0) {
                bonus.str += allStat; bonus.dex += allStat;
                bonus.int_ += allStat; bonus.luk += allStat;
            }
        } else {
            bonus.str = tier.getIntValue("str");
            bonus.dex = tier.getIntValue("dex");
            bonus.int_ = tier.getIntValue("int");
            bonus.luk = tier.getIntValue("luk");
            bonus.pad = tier.getIntValue("pad");
            bonus.mad = tier.getIntValue("mad");
            bonus.mhp = tier.getIntValue("mhp");
            bonus.mmp = tier.getIntValue("mmp");
            int allStat = tier.getIntValue("allStat");
            if (allStat > 0) {
                bonus.str += allStat; bonus.dex += allStat;
                bonus.int_ += allStat; bonus.luk += allStat;
            }
        }

        JSONObject statsPercent = tier.getJSONObject("statsPercent");
        if (statsPercent != null) {
            bonus.strR = statsPercent.getIntValue("strR");
            bonus.dexR = statsPercent.getIntValue("dexR");
            bonus.intR = statsPercent.getIntValue("intR");
            bonus.lukR = statsPercent.getIntValue("lukR");
            bonus.mhpR = statsPercent.getIntValue("mhpR");
            bonus.mmpR = statsPercent.getIntValue("mmpR");
        }

        int finalDamage = tier.getIntValue("finalDamage");
        if (finalDamage != 0) bonus.putCombatStat("fdR", finalDamage);

        JSONObject combat = tier.getJSONObject("combatStats");
        if (combat != null) {
            for (String key : combat.keySet()) {
                int val = combat.getIntValue(key);
                if (val != 0) bonus.putCombatStat(key, val);
            }
        }

        JSONArray skills = tier.getJSONArray("skills");
        if (skills == null) skills = tier.getJSONArray("skillLevels");
        if (skills != null) {
            for (int j = 0; j < skills.size(); j++) {
                JSONObject sk = skills.getJSONObject(j);
                if (sk == null) continue;
                int id = sk.getIntValue("id");
                if (id == 0) id = sk.getIntValue("skillId");
                int level = sk.getIntValue("level");
                if (id > 0 && level > 0) bonus.skillLevels.put(id, level);
            }
        }

        JSONArray mods = tier.getJSONArray("skillMods");
        if (mods != null) {
            for (int j = 0; j < mods.size(); j++) {
                JSONObject mod = mods.getJSONObject(j);
                if (mod == null) continue;
                int skillId = mod.getIntValue("skillId");
                if (skillId <= 0) continue;
                int addAttack = mod.getIntValue("addAttackCount");
                int addLevel = mod.getIntValue("addLevel");
                String type = mod.getString("type");
                if (addAttack > 0 || "attackCount".equals(type))
                    bonus.skillMods.add(SetSkillMod.attackCount(skillId, addAttack));
                else if (addLevel > 0)
                    bonus.skillMods.add(SetSkillMod.level(skillId, addLevel));
            }
        }
        return bonus;
    }

    /** 反向序列化（web 预览/导入用）：SetDefinition -> tiers_json 字符串。 */
    public static String toTiersJson(SetDefinition def) {
        JSONObject root = new JSONObject();
        root.put("schemaVersion", 2);
        JSONArray tiers = new JSONArray();
        for (Map.Entry<Integer, SetBonus> e : def.tiers.entrySet()) {
            SetBonus b = e.getValue();
            JSONObject tier = new JSONObject();
            tier.put("count", e.getKey());
            tier.put("enabled", b.tierEnabled);
            JSONObject stats = new JSONObject();
            stats.put("str", b.str); stats.put("dex", b.dex);
            stats.put("int", b.int_); stats.put("luk", b.luk);
            stats.put("pad", b.pad); stats.put("mad", b.mad);
            stats.put("pdd", b.pdd); stats.put("mdd", b.mdd);
            stats.put("acc", b.acc); stats.put("eva", b.eva);
            stats.put("mhp", b.mhp); stats.put("mmp", b.mmp);
            stats.put("speed", b.speed); stats.put("jump", b.jump);
            tier.put("stats", stats);
            if (!b.combatStats.isEmpty()) tier.put("combatStats", new JSONObject(b.combatStats));
            if (!b.skillLevels.isEmpty()) {
                JSONArray skills = new JSONArray();
                for (Map.Entry<Integer, Integer> sk : b.skillLevels.entrySet()) {
                    JSONObject o = new JSONObject();
                    o.put("id", sk.getKey()); o.put("level", sk.getValue());
                    skills.add(o);
                }
                tier.put("skills", skills);
            }
            tiers.add(tier);
        }
        root.put("tiers", tiers);
        return root.toJSONString();
    }
}
