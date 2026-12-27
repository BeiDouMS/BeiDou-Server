/*
 This file is part of the OdinMS Maple Story Server
 Copyright (C) 2008 ~ 2010 Patrick Huy <patrick.huy@frz.cc>
 Matthias Butz <matze@odinms.de>
 Jan Christian Meyer <vimes@odinms.de>

 This program is free software: you can redistribute it and/or modify
 it under the terms of the GNU Affero General Public License version 3
 as published by the Free Software Foundation. You may not use, modify
 or distribute this program under any other version of the
 GNU Affero General Public License.

 This program is distributed in the hope that it will be useful,
 but WITHOUT ANY WARRANTY; without even the implied warranty of
 MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License
 along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.gms.server.life;

import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.MonsterDropMapper;
import org.gms.config.GameConfig;
import org.gms.constants.inventory.ItemConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.provider.Data;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.DataTool;
import org.gms.provider.wz.WZFiles;
import org.gms.server.ItemInformationProvider;
import org.gms.util.DatabaseConnection;
import org.gms.util.Pair;
import org.gms.util.Randomizer;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class MonsterInformationProvider {
    private static final Logger log = LoggerFactory.getLogger(MonsterInformationProvider.class);
    // Author : LightPepsi

    private static final MonsterInformationProvider instance = new MonsterInformationProvider();

    public static MonsterInformationProvider getInstance() {
        return instance;
    }

    private volatile MonsterDropCache cache = new MonsterDropCache(List.of(), MonsterInformationProvider::load);

    // Bumped on every reload (clearDrops). Clients cache drops keyed by this
    // version so they refetch only when the server's drop tables actually change.
    private final AtomicLong dropDataVersion = new AtomicLong(0);

    public long getDropDataVersion() {
        return dropDataVersion.get();
    }

    private final Map<Pair<Integer, Integer>, Integer> mobAttackAnimationTime = new HashMap<>();
    private final Map<MobSkill, Integer> mobSkillAnimationTime = new HashMap<>();

    private final Map<Integer, Pair<Integer, Integer>> mobAttackInfo = new HashMap<>();

    private final Map<Integer, Boolean> mobBossCache = new HashMap<>();
    private final Map<Integer, String> mobNameCache = new HashMap<>();

    protected MonsterInformationProvider() {
        retrieveGlobal();
    }

    public final List<MonsterGlobalDropEntry> getRelevantGlobalDrops(int mapid) {
        int continentid = mapid / 100000000;

        var snapshot = cache;
        return new ArrayList<>(snapshot.continents.computeIfAbsent(continentid, cid -> {
            List<MonsterGlobalDropEntry> contiItems = new ArrayList<>();

            for (MonsterGlobalDropEntry e : snapshot.global) {
                if (e.continentid < 0 || e.continentid == cid) {
                    contiItems.add(e);
                }
            }

            return List.copyOf(contiItems);
        }));
    }

    private static List<MonsterDropEntry> load(int id) throws SQLException {
        try (Connection con = DatabaseConnection.getConnection()) {
            return BorrowedMapper.call(con, MonsterDropMapper.class, mapper -> mapper.byMonster(id));
        }
    }

    private volatile boolean globalReady;

    /** Only allow a quest fallback after checking all forms and global rows on one snapshot. */
    public boolean hasNoDropSource(int mapId, int itemId, int... forms) {
        if (!globalReady || forms.length == 0) return false;
        var snapshot = cache;
        try {
            for (var row : snapshot.global) {
                if (row.itemId == itemId && (row.continentid < 0 || row.continentid == mapId / 100000000)) return false;
            }
            for (int form : forms) {
                for (var row : snapshot.get(form)) if (row.itemId == itemId) return false;
            }
            return cache == snapshot;
        } catch (SQLException e) {
            log.warn("Cannot confirm quest drop sources for item {}", itemId, e);
            return false;
        }
    }

    private boolean retrieveGlobal() {
        try (Connection con = DatabaseConnection.getConnection()) {
            var global = BorrowedMapper.call(con, MonsterDropMapper.class, MonsterDropMapper::global);
            cache = new MonsterDropCache(global, MonsterInformationProvider::load);
            globalReady = true;
            return true;
        } catch (SQLException e) {
            log.error("Error retrieving global drops, keeping the previous snapshot", e);
            return false;
        }
    }

    private static List<MonsterDropEntry> drops(MonsterDropCache snapshot, int monsterId) {
        try {
            return snapshot.get(monsterId);
        } catch (SQLException e) {
            log.error("Error retrieving drops for monster {}", monsterId, e);
            return List.of();
        }
    }

    public List<MonsterDropEntry> retrieveEffectiveDrop(final int monsterId) {
        var snapshot = cache;
        var list = drops(snapshot, monsterId);
        if (list.isEmpty() || !GameConfig.getServerBoolean("use_multiple_same_equip_drop")) return list;
        var multi = snapshot.multi.computeIfAbsent(monsterId, id -> list.stream()
                .filter(entry -> ItemConstants.isEquipment(entry.itemId) && entry.Maximum > 1)
                .toList());
        if (multi.isEmpty()) return list;
        var result = new ArrayList<>(list);
        for (var entry : multi) {
            int quantity = Randomizer.rand(entry.Minimum, entry.Maximum);
            for (int i = 1; i < quantity; i++) result.add(entry);
        }
        return result;
    }

    public final List<MonsterDropEntry> retrieveDrop(final int monsterId) {
        return drops(cache, monsterId);
    }

    public final List<Integer> retrieveDropPool(final int monsterId) {
        var snapshot = cache;
        return dropPool(snapshot, monsterId, drops(snapshot, monsterId));
    }

    // 窃取权重和掉落下标必须使用同一代，避免热重载时选中另一件物品。
    public MonsterDropEntry chooseStealDrop(int monsterId) {
        var snapshot = cache;
        var entries = drops(snapshot, monsterId);
        var weights = dropPool(snapshot, monsterId, entries);
        if (weights.isEmpty()) return null;
        int draw = java.util.concurrent.ThreadLocalRandom.current().nextInt(weights.getLast());
        for (int i = 0; i < weights.size(); i++) {
            if (draw < weights.get(i)) return entries.get(i);
        }
        return null;
    }

    private List<Integer> dropPool(MonsterDropCache snapshot, int monsterId, List<MonsterDropEntry> dropList) {
        if (dropList.isEmpty()) return List.of();
        boolean allowQuest = GameConfig.getServerBoolean("allow_steal_quest_item");
        return snapshot.chances(allowQuest).computeIfAbsent(monsterId, id -> {
            ItemInformationProvider ii = ItemInformationProvider.getInstance();
            List<Integer> ret = new ArrayList<>();

            int accProp = 0;
            for (MonsterDropEntry mde : dropList) {
                if (
                      allowQuest ||
                      !ii.isQuestItem(mde.itemId) && !ii.isPartyQuestItem(mde.itemId)
                ) {
                    accProp += mde.chance;
                }
                ret.add(accProp);
            }

            if (accProp <= 0) {
                ret.clear();    // don't accept mobs dropping no relevant items
            }
            return List.copyOf(ret);
        });
    }

    public final void setMobAttackAnimationTime(int monsterId, int attackPos, int animationTime) {
        mobAttackAnimationTime.put(new Pair<>(monsterId, attackPos), animationTime);
    }

    public final Integer getMobAttackAnimationTime(int monsterId, int attackPos) {
        Integer time = mobAttackAnimationTime.get(new Pair<>(monsterId, attackPos));
        return time == null ? 0 : time;
    }

    public final void setMobSkillAnimationTime(MobSkill skill, int animationTime) {
        mobSkillAnimationTime.put(skill, animationTime);
    }

    public final Integer getMobSkillAnimationTime(MobSkill skill) {
        Integer time = mobSkillAnimationTime.get(skill);
        return time == null ? 0 : time;
    }

    public final void setMobAttackInfo(int monsterId, int attackPos, int mpCon, int coolTime) {
        mobAttackInfo.put((monsterId << 3) + attackPos, new Pair<>(mpCon, coolTime));
    }

    public final Pair<Integer, Integer> getMobAttackInfo(int monsterId, int attackPos) {
        if (attackPos < 0 || attackPos > 7) {
            return null;
        }
        return mobAttackInfo.get((monsterId << 3) + attackPos);
    }

    public static ArrayList<Pair<Integer, String>> getMobsIDsFromName(String search) {
        DataProvider dataProvider = DataProviderFactory.getDataProvider(WZFiles.STRING);
        ArrayList<Pair<Integer, String>> retMobs = new ArrayList<>();
        Data data = dataProvider.getData("Mob.img");
        List<Pair<Integer, String>> mobPairList = new LinkedList<>();
        for (Data mobIdData : data.getChildren()) {
            int mobIdFromData = Integer.parseInt(mobIdData.getName());
            String mobNameFromData = DataTool.getString(mobIdData.getChildByPath("name"), "NO-NAME");
            mobPairList.add(new Pair<>(mobIdFromData, mobNameFromData));
        }
        for (Pair<Integer, String> mobPair : mobPairList) {
            if (mobPair.getRight().toLowerCase().contains(search.toLowerCase())) {
                retMobs.add(mobPair);
            }
        }
        return retMobs;
    }

    public boolean isBoss(int id) {
        Boolean boss = mobBossCache.get(id);
        if (boss == null) {
            try {
                boss = LifeFactory.getMonster(id).isBoss();
            } catch (NullPointerException npe) {
                boss = false;
            } catch (Exception e) {   //nonexistant mob
                boss = false;

                log.warn("Non-existent mob id {}", id, e);
            }

            mobBossCache.put(id, boss);
        }

        return boss;
    }

    public String getMobNameFromId(int id) {
        String mobName = mobNameCache.get(id);
        if (mobName == null) {
            DataProvider dataProvider = DataProviderFactory.getDataProvider(WZFiles.STRING);
            Data mobData = dataProvider.getData("Mob.img");

            mobName = DataTool.getString(mobData.getChildByPath(id + "/name"), "");
            mobNameCache.put(id, mobName);
        }

        return mobName;
    }

    public final synchronized boolean clearDrops() {
        if (!retrieveGlobal()) return false;
        dropDataVersion.incrementAndGet();
        return true;
    }
}
