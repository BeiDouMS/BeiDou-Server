/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

package org.gms.server.expeditions;

import org.gms.config.GameConfig;

/**
 * @author Alan (SharpAceX)
 */

public enum ExpeditionType {
    BALROG_EASY(3, 30, 50, 999, 5, 105100100, 105100400, 8830007),
    BALROG_NORMAL(6, 30, 50, 999, 5, 105100100, 105100300, 8830000),
    SCARGA(6, 30, 100, 999, 5),
    SHOWA(3, 30, 100, 999, 5),
    ZAKUM(6, 30, 50, 999, 5),
    HORNTAIL(6, 30, 100, 999, 5),
    CHAOS_ZAKUM(6, 30, 120, 999, 5),
    CHAOS_HORNTAIL(6, 30, 120, 999, 5),
    ARIANT(2, 7, 20, 30, 5),
    ARIANT1(2, 7, 20, 30, 5),
    ARIANT2(2, 7, 20, 30, 5),
    PINKBEAN(6, 30, 120, 999, 5),
    CWKPQ(6, 30, 90, 999, 5),   // CWKPQ min-level 90, found thanks to Cato
    // 2026-12-08 用户拍板新增：梦幻主题公园狮王 / 克雷塞尔（连地图移植自 20dalu 资源）
    SCARLION(6, 30, 100, 999, 5),  // 心疤狮王 9420546，地图 551030200 阴森世界
    KREXEL(6, 30, 100, 999, 5),    // 克雷塞尔 9420520，地图 541000300 神秘通道3
    // 专属战场与剧情房使用不同图号。准入和审计共用同一组战场、本体及脚本名。
    VONBON(125, 105200500, 105200111, 8910100),
    PIERRE(125, 105200600, 105200211, 8900100),
    CQ(125, 105200700, 105200311, 8920100),
    VELLUM(125, 105200800, 105200411, 8930100),
    AKAYRUM(140, 272030300, 272030400, 8860000);

    private final int minSize;
    private final int maxSize;
    private final int minLevel;
    private final int maxLevel;
    private final int registrationMinutes;

    private final int lobbyMap;
    private final int battleMap;
    private final int finalMob;

    ExpeditionType(int minSize, int maxSize, int minLevel, int maxLevel, int minutes) {
        this(minSize, maxSize, minLevel, maxLevel, minutes, 0, 0, 0);
    }

    ExpeditionType(int minLevel, int lobbyMap, int battleMap, int finalMob) {
        this(6, 30, minLevel, 999, 5, lobbyMap, battleMap, finalMob);
    }

    ExpeditionType(int minSize, int maxSize, int minLevel, int maxLevel, int minutes,
                   int lobbyMap, int battleMap, int finalMob) {
        this.lobbyMap = lobbyMap;
        this.battleMap = battleMap;
        this.finalMob = finalMob;
        this.minSize = minSize;
        this.maxSize = maxSize;
        this.minLevel = minLevel;
        this.maxLevel = maxLevel;
        this.registrationMinutes = minutes;
    }

    public boolean hasDedicatedBattle() { return battleMap != 0; }
    /** 旧蝙蝠怪脚本的名字和实例键不遵循鲁塔命名规则。 */
    public String battleScript() {
        return switch (this) {
            case BALROG_NORMAL -> "BalrogBattle";
            case BALROG_EASY -> "BalrogBattle_Easy";
            default -> name() + "Battle";
        };
    }

    public String battleInstance(int channel) {
        return switch (this) {
            case BALROG_NORMAL -> "Balrog" + channel;
            case BALROG_EASY -> "BalrogEasy" + channel;
            default -> name() + channel;
        };
    }

    public boolean requiresRootAbyssKey() {
        return this == VONBON || this == PIERRE || this == CQ || this == VELLUM;
    }

    public int getLobbyMap() { return lobbyMap; }
    public int getBattleMap() { return battleMap; }
    public int getFinalMob() { return finalMob; }

    public int getMinSize() {
        return !GameConfig.getServerBoolean("use_enable_solo_expeditions") ? minSize : 1;
    }

    public int getMaxSize() {
        return maxSize;
    }

    public int getMinLevel() {
        return minLevel;
    }

    public int getMaxLevel() {
        return maxLevel;
    }

    public int getRegistrationMinutes() {
        return registrationMinutes;
    }
}
