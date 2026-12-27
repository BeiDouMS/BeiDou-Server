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
package org.gms.client;

import org.gms.constants.HexaMatrixConstants;
import org.gms.server.HeroOrigin;
import org.gms.server.StatEffect;
import org.gms.server.life.Element;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;

public class Skill {
    private final int id;
    private final List<StatEffect> effects = new ArrayList<>();
    private Element element;
    private int animationTime;
    private final int job;
    private boolean action;
    private boolean notCooltimeReset;

    public boolean isNotCooltimeReset() {
        // 旧模板可能没有此标志。超越符文和特殊核心均不得缩短起源技的持久化冷却。
        return notCooltimeReset || id == HeroOrigin.SLASH;
    }

    void setNotCooltimeReset(boolean value) { notCooltimeReset = value; }

    public Skill(int id) {
        this.id = id;
        this.job = id / 10000;
    }

    public int getId() {
        return id;
    }

    // Swap the full published scheme once. Already running casts keep their old effect.
    private static volatile Map<Integer, Map<Integer, StatEffect>> published = Map.of();

    public static void publishEffects(Map<Integer, Map<Integer, StatEffect>> effects) {
        var copy = new HashMap<Integer, Map<Integer, StatEffect>>();
        effects.forEach((skillId, levels) -> copy.put(skillId, Map.copyOf(levels)));
        published = Map.copyOf(copy);
    }

    public StatEffect getBaseEffect(int level) {
        return effects.get(level - 1);
    }

    public StatEffect getEffect(int level) {
        var levels = published.get(id);
        if (levels != null) {
            var override = levels.get(level);
            if (override != null) return override;
        }
        return getBaseEffect(level);
    }

    public int getMaxLevel() {
        return effects.size();
    }

    public boolean isFourthJob() {
        if (job == 2212) {
            return false;
        }
        if (id == 22170001 || id == 22171003 || id == 22171004 || id == 22181002 || id == 22181003) {
            return true;
        }
        return job % 10 == 2;
    }

    public void setElement(Element elem) {
        element = elem;
    }

    public Element getElement() {
        return element;
    }

    public int getAnimationTime() {
        return animationTime;
    }

    public void setAnimationTime(int time) {
        animationTime = time;
    }

    public void incAnimationTime(int time) {
        animationTime += time;
    }

    public boolean isBeginnerSkill() {
        return id % 10000000 < 10000;
    }

    /**
     * [VSkill] 判定是否 V 矩阵技能（5转 40000-40005 + 6转 HEXA 全量）。
     * 权威依据：197 Skill.java:862-874 isVSkill()（id/10000 ∈ 40000..40005）；
     * 6转扩展依据：197 HexaMatrixConstants.java:34-72 connectSkill 全量 + s9 同表
     * HexaMatrixConstants.isSixthJobSkill()。
     * 实例方法供释放/伤害/冷却/buff 路径按 skill 对象判定；静态方法供 id 直达判定。
     */
    public boolean isVSkill() {
        return isVSkill(this.id);
    }

    public static boolean isVSkill(int skillId) {
        int job = skillId / 10000;
        if (job >= 40000 && job <= 40005) {
            return true;
        }
        return HexaMatrixConstants.isSixthJobSkill(skillId);
    }

    public void setAction(boolean act) {
        action = act;
    }

    public boolean getAction() {
        return action;
    }

    public void addLevelEffect(StatEffect effect) {
        effects.add(effect);
    }
}