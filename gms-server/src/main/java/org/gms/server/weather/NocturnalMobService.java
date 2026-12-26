/*
 This file is part of a Maple Story Server and is redistributed under the
    licence below
 Copyright (C) 2026 this project

 This program is free software: you can redistribute it and/or modify
 it under the terms of the GNU Affero General Public License as
 published by the Free Software Foundation version 3 as published by
 the Free Software Foundation. You may not use, modify or distribute
 this program under any other version of the GNU Affero General Public License.
*/
package org.gms.server.weather;

import org.gms.server.life.LifeFactory;
import org.gms.server.life.Monster;
import org.gms.server.life.SpawnPoint;
import org.gms.server.maps.MapleMap;
import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/**
 * 每个 MapleMap 独享一份状态。不同世界、频道或地图实例不共用计数，也不由静态表持有地图。
 * 进图、天气广播、最后一人离开均在地图读写锁外进入，防止两次回调同时补位。
 */
public final class NocturnalMobService {
    private static final Logger LOG = LoggerFactory.getLogger(NocturnalMobService.class);

    enum Pool {
        HENESYS(3, 5, 2300100),
        ELLINIA(4, 6, 3000001, 3230101),
        KERNING_CITY(3, 5, 2130103),
        PERION(3, 4, 3210100),
        LITH_HARBOUR(3, 5, 3230102);

        final int min;
        final int max;
        final int[] ids;

        Pool(int min, int max, int... ids) {
            this.min = min;
            this.max = max;
            this.ids = ids;
        }

        static Pool of(int mapId) {
            // 生物群系只取实际地区，不受管理员临时将地图气候改到其他地区的影响。
            return switch (WeatherRegion.forMap(mapId)) {
                case HENESYS -> HENESYS;
                case ELLINIA -> ELLINIA;
                case KERNING_CITY -> KERNING_CITY;
                case PERION -> PERION;
                case LITH_HARBOUR -> LITH_HARBOUR;
                default -> null;
            };
        }
    }

    /** 以不可变的类型标记区分同 ID 原生怪。出生和移除两处均不操作原生刷新计数。 */
    private static final class Visitor extends Monster {
        final Point origin;

        Visitor(Monster template, SpawnPoint anchor) {
            super(template);
            origin = new Point(anchor.getPosition());
            setPosition(new Point(origin));
            setFh(anchor.getFh());
            setF(anchor.getF());
        }
    }

    public static boolean isVisitor(Monster monster) {
        return monster instanceof Visitor;
    }

    private final IntFunction<Monster> factory;
    private final List<Visitor> living = new ArrayList<>();
    private volatile int target;
    private boolean closed;

    public NocturnalMobService() {
        this(LifeFactory::getMonster);
    }

    NocturnalMobService(IntFunction<Monster> factory) {
        this.factory = factory;
    }

    public boolean active() {
        return target > 0;
    }

    public synchronized void close() {
        closed = true;
        // MapleMap.dispose 会统一释放地图物件，不能再重复发送死亡事件。
        living.clear();
        target = 0;
    }

    public synchronized void onLeave(MapleMap map) {
        if (active() && map.getCharacters().isEmpty()) {
            clear(map);
        }
    }

    public synchronized void refresh(MapleMap map, Supplier<List<SpawnPoint>> anchors) {
        if (closed) {
            return;
        }
        try {
            Pool pool = Pool.of(map.getId());
            if (pool == null || !WeatherService.isNight() || !map.usesWeatherEcology() || map.getCharacters().isEmpty()) {
                clear(map);
                return;
            }
            List<SpawnPoint> candidates = new ArrayList<>();
            Set<Point> reserved = new HashSet<>();
            living.removeIf(mob -> !present(map, mob));
            for (Visitor mob : living) {
                reserved.add(mob.origin);
            }
            boolean hasAnchor = false;
            for (SpawnPoint anchor : anchors.get()) {
                if (anchor.getMobTime() != 0 || anchor.isBossSpawn() || anchor.getDenySpawn() || anchor.getFh() <= 0) {
                    continue;
                }
                hasAnchor = true;
                // 刷怪倍率会使多个 SpawnPoint 共用同一位置，只借一次，绝不消费其监听或冷却。
                if (reserved.add(anchor.getPosition())) {
                    candidates.add(anchor);
                }
            }
            if (!hasAnchor) {
                clear(map);
                return;
            }
            var rng = ThreadLocalRandom.current();
            if (!active()) {
                target = rng.nextInt(pool.min, pool.max + 1);
            }
            if (living.size() >= target) {
                return;
            }
            Collections.shuffle(candidates, rng);
            for (SpawnPoint anchor : candidates) {
                if (living.size() >= target || !map.getSummonState()) {
                    break;
                }
                if (anchor.getDenySpawn()) {
                    continue;
                }
                Monster template = factory.apply(pool.ids[rng.nextInt(pool.ids.length)]);
                if (template == null || template.isBoss() || !template.isAlive()) {
                    continue;
                }
                Visitor mob = new Visitor(template, anchor);
                try {
                    map.spawnMonster(mob);
                } finally {
                    // spawn 可能被脚本拒绝，或在插入后广播异常。仅登记地图实际持有的同一对象。
                    if (present(map, mob)) {
                        living.add(mob);
                    }
                }
            }
        } catch (RuntimeException failure) {
            // 失败不打断其余地图、进图和时钟广播，下一次同步可重试。
            LOG.warn(I18nUtil.getLogMessage("Weather.nocturnal.failure", map.getId()), failure);
        }
    }

    private boolean present(MapleMap map, Monster monster) {
        return monster.isAlive() && map.getMonsterByOid(monster.getObjectId()) == monster;
    }

    private void clear(MapleMap map) {
        // 单只怪的客户端广播失败也不能中断离图。保留仍在图内的对象以便重试。
        for (int i = living.size() - 1; i >= 0; --i) {
            Visitor mob = living.get(i);
            try {
                if (present(map, mob)) {
                    map.killMonster(mob, null, false, 0);
                }
                if (!present(map, mob)) {
                    living.remove(i);
                }
            } catch (RuntimeException failure) {
                LOG.warn(I18nUtil.getLogMessage("Weather.nocturnal.failure", map.getId()), failure);
            }
        }
        if (living.isEmpty()) {
            target = 0;
        }
    }
}
