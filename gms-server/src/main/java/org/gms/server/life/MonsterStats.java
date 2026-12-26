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
package org.gms.server.life;

import org.gms.provider.Data;
import org.gms.provider.DataTool;
import org.gms.server.life.LifeFactory.BanishInfo;
import org.gms.server.life.LifeFactory.loseItem;
import org.gms.server.life.LifeFactory.selfDestruction;
import org.gms.util.Pair;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * @author Frz
 */
public class MonsterStats {
    public boolean changeable;
    public long hp;
    public int exp, mp, level, PADamage, PDDamage, MADamage, MDDamage, dropPeriod, cp, buffToGive = -1, removeAfter, acc, eva;
    public boolean boss, undead, ffaLoot, isExplosiveReward, firstAttack, removeOnMiss;
    public String name;
    public Map<String, Integer> animationTimes = new HashMap<>();
    public Map<Element, ElementalEffectiveness> resistance = new HashMap<>();
    public List<Integer> revives = Collections.emptyList();
    public byte tagColor, tagBgColor;
    public Set<MobSkillId> skills = new HashSet<>();
    public Pair<Integer, Integer> cool = null;
    public BanishInfo banish = null;
    public List<loseItem> loseItem = null;
    public selfDestruction selfDestruction = null;
    public int fixedStance = 0;
    /** 物理/魔法防御率（%），对应高版本 WZ PDRate / MDRate；v83 WZ 无此节点时保持 0，
     *  calcDmgMax 走 DefenseCalculator.convertFixedDefenseToRate(PDDamage/MDDamage) 兜底。 */
    public int pdr, mdr;
    public boolean friendly;
    public int movetype = -1;    //怪物类型，-1=未知，0=stand（陆地），1=fly（飞天）
    public int imgwidth = 0;     //第一帧图片宽度
    public int imgheight = 0;    //第一帧图片高度
    public int bboxMinX = 0;
    public int bboxMinY = 0;
    public int bboxMaxX = 0;
    public int bboxMaxY = 0;
    public boolean bboxValid = false;

    public void setChange(boolean change) {
        this.changeable = change;
    }

    public boolean isChangeable() {
        return changeable;
    }

    public int getExp() {
        return exp;
    }

    public void setExp(int exp) {
        this.exp = exp;
    }

    /** 先读原始值，旧的 int 节点在 getData() 时已收窄，改用 longValue() 也无法还原。 */
    static long readMaxHp(Data info) {
        Data field = info.getChildByPath("maxHP");
        if (field == null) return 0;
        String raw = field.getAttributeValue("value");
        if (raw == null) {
            Object value = field.getData();
            if (value instanceof Number number) return Math.max(0L, number.longValue());
            if (!(value instanceof String text)) return 0;
            raw = text;
        }
        raw = raw.trim();
        if (raw.endsWith("%")) raw = raw.substring(0, raw.length() - 1);
        try {
            return Math.max(0L, Long.parseLong(raw));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    // 皮埃尔 8900101 是实际换装阶段，原始颜色 0/0。仅该形态缺色时借用主形态。
    void loadGauge(int id, Data info, Set<Integer> portraits, IntFunction<Data> monsterData) {
        if (!isBoss()) return;
        if (portraits.contains(id)) {
            setTagColor(DataTool.getIntConvert("hpTagColor", info, 0));
            setTagBgColor(DataTool.getIntConvert("hpTagBgcolor", info, 0));
        }
        if (id == 8900101 && getTagColor() == 0 && portraits.contains(8900100)) {
            Data main = monsterData.apply(8900100);
            Data base = main == null ? null : main.getChildByPath("info");
            if (base == null) return;
            setTagColor(DataTool.getIntConvert("hpTagColor", base, 0));
            setTagBgColor(DataTool.getIntConvert("hpTagBgcolor", base, 0));
        }
    }

    public long getHp() {
        return hp;
    }

    public void setHp(long hp) {
        this.hp = hp;
    }

    public int getMp() {
        return mp;
    }

    public void setMp(int mp) {
        this.mp = mp;
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    public int removeAfter() {
        return removeAfter;
    }

    public void setRemoveAfter(int removeAfter) {
        this.removeAfter = removeAfter;
    }

    public int getDropPeriod() {
        return dropPeriod;
    }

    public void setDropPeriod(int dropPeriod) {
        this.dropPeriod = dropPeriod;
    }

    public void setBoss(boolean boss) {
        this.boss = boss;
    }

    public boolean isBoss() {
        return boss;
    }

    public int getPdr() {
        return pdr;
    }

    public void setPdr(int pdr) {
        this.pdr = Math.max(0, Math.min(100, pdr));
    }

    public int getMdr() {
        return mdr;
    }

    public void setMdr(int mdr) {
        this.mdr = Math.max(0, Math.min(100, mdr));
    }

    public void setFfaLoot(boolean ffaLoot) {
        this.ffaLoot = ffaLoot;
    }

    public boolean isFfaLoot() {
        return ffaLoot;
    }

    public void setAnimationTime(String name, int delay) {
        animationTimes.put(name, delay);
    }

    public int getAnimationTime(String name) {
        Integer ret = animationTimes.get(name);
        if (ret == null) {
            return 500;
        }
        return ret;
    }

    public boolean isMobile() {
        return animationTimes.containsKey("move") || animationTimes.containsKey("fly");
    }

    public List<Integer> getRevives() {
        return revives;
    }

    public void setRevives(List<Integer> revives) {
        this.revives = revives;
    }

    public void setUndead(boolean undead) {
        this.undead = undead;
    }

    public boolean isUndead() {
        return undead;
    }

    public void setEffectiveness(Element e, ElementalEffectiveness ee) {
        resistance.put(e, ee);
    }

    public ElementalEffectiveness getEffectiveness(Element e) {
        ElementalEffectiveness elementalEffectiveness = resistance.get(e);
        if (elementalEffectiveness == null) {
            return ElementalEffectiveness.NORMAL;
        } else {
            return elementalEffectiveness;
        }
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public byte getTagColor() {
        return tagColor;
    }

    public void setTagColor(int tagColor) {
        this.tagColor = (byte) tagColor;
    }

    public byte getTagBgColor() {
        return tagBgColor;
    }

    public void setTagBgColor(int tagBgColor) {
        this.tagBgColor = (byte) tagBgColor;
    }

    public void setSkills(Set<MobSkillId> skills) {
        this.skills = skills;
    }

    public Set<MobSkillId> getSkills() {
        return Collections.unmodifiableSet(this.skills);
    }

    public int getNoSkills() {
        return this.skills.size();
    }

    public boolean hasSkill(int skillId, int level) {
        for (MobSkillId skill : skills) {
            if (skill.type().getId() == skillId && skill.level() == level) {
                return true;
            }
        }
        return false;
    }

    public void setFirstAttack(boolean firstAttack) {
        this.firstAttack = firstAttack;
    }

    public boolean isFirstAttack() {
        return firstAttack;
    }

    public void setBuffToGive(int buff) {
        this.buffToGive = buff;
    }

    public int getBuffToGive() {
        return buffToGive;
    }

    void removeEffectiveness(Element e) {
        resistance.remove(e);
    }

    public BanishInfo getBanishInfo() {
        return banish;
    }

    public void setBanishInfo(BanishInfo banish) {
        this.banish = banish;
    }

    public int getPADamage() {
        return PADamage;
    }

    public void setPADamage(int PADamage) {
        this.PADamage = PADamage;
    }

    public int getCP() {
        return cp;
    }

    public void setCP(int cp) {
        this.cp = cp;
    }

    public List<loseItem> loseItem() {
        return loseItem;
    }

    public void addLoseItem(loseItem li) {
        if (loseItem == null) {
            loseItem = new LinkedList<>();
        }
        loseItem.add(li);
    }

    public selfDestruction selfDestruction() {
        return selfDestruction;
    }

    public void setSelfDestruction(selfDestruction sd) {
        this.selfDestruction = sd;
    }

    public void setExplosiveReward(boolean isExplosiveReward) {
        this.isExplosiveReward = isExplosiveReward;
    }

    public boolean isExplosiveReward() {
        return isExplosiveReward;
    }

    public void setRemoveOnMiss(boolean removeOnMiss) {
        this.removeOnMiss = removeOnMiss;
    }

    public boolean removeOnMiss() {
        return removeOnMiss;
    }

    public void setCool(Pair<Integer, Integer> cool) {
        this.cool = cool;
    }

    public Pair<Integer, Integer> getCool() {
        return cool;
    }

    public int getPDDamage() {
        return PDDamage;
    }

    public int getMADamage() {
        return MADamage;
    }

    public int getMDDamage() {
        return MDDamage;
    }

    public boolean isFriendly() {
        return friendly;
    }

    public void setFriendly(boolean value) {
        this.friendly = value;
    }

    public void setPDDamage(int PDDamage) {
        this.PDDamage = PDDamage;
    }

    public void setMADamage(int MADamage) {
        this.MADamage = MADamage;
    }

    public void setMDDamage(int MDDamage) {
        this.MDDamage = MDDamage;
    }

    public int getFixedStance() {
        return this.fixedStance;
    }

    public void setFixedStance(int stance) {
        this.fixedStance = stance;
    }

    /**
     * 怪物类型，-1=未知，0=stand（陆地怪物），1=fly（飞天怪物）
     * @return
     */
    public int getMovetype() {
        return movetype;
    }
    /**
     * 怪物类型，-1=未知，0=stand（陆地怪物），1=fly（飞天怪物）
     * @return
     */
    public void setMovetype(int movetype) {
        this.movetype = movetype;
    }

    /**
     * 设置第一帧图片的宽度
     * @param imgwidth
     */
    public void setImgwidth(int imgwidth) {
        this.imgwidth = imgwidth;
    }

    /**
     * 设置第一帧图片的高度
     * @param imgheight
     */
    public void setImgheight(int imgheight) {
        this.imgheight = imgheight;
    }

    /**
     * 取第一帧图片的宽度
     * @return
     */
    public int getImgwidth() {
        return this.imgwidth;
    }

    /**
     * 取第一帧图片的高度
     * @return
     */
    public int getImgheight() {
        return this.imgheight;
    }

    /**
     * 设置怪物碰撞框（相对 origin 的 lt/rb）
     */
    public void setBbox(int minX, int minY, int maxX, int maxY) {
        this.bboxMinX = minX;
        this.bboxMinY = minY;
        this.bboxMaxX = maxX;
        this.bboxMaxY = maxY;
        this.bboxValid = true;
    }

    /**
     * 是否已计算碰撞框
     */
    public boolean hasBbox() {
        return bboxValid;
    }

    /**
     * 碰撞框相对 lt.x
     */
    public int getBboxMinX() {
        return bboxMinX;
    }

    /**
     * 碰撞框相对 lt.y
     */
    public int getBboxMinY() {
        return bboxMinY;
    }

    /**
     * 碰撞框相对 rb.x
     */
    public int getBboxMaxX() {
        return bboxMaxX;
    }

    /**
     * 碰撞框相对 rb.y
     */
    public int getBboxMaxY() {
        return bboxMaxY;
    }

    /**
     * 碰撞框宽度（相对值）
     */
    public int getBboxWidth() {
        if (bboxValid) {
            return Math.max(0, bboxMaxX - bboxMinX);
        }
        return imgwidth;
    }

    /**
     * 碰撞框高度（相对值）
     */
    public int getBboxHeight() {
        if (bboxValid) {
            return Math.max(0, bboxMaxY - bboxMinY);
        }
        return imgheight;
    }

    /**
     * 大体型判定：用于决定是否启用碰撞框距离检测
     */
    public boolean isLargeSize() {
        int width = getBboxWidth();
        int height = getBboxHeight();
        if (width <= 0 || height <= 0) {
            return false;
        }
        // 宽高或面积满足阈值即可视为大体型
        return width >= 160 || height >= 160 || width * height >= 25000;
    }

    public MonsterStats copy() {
        MonsterStats copy = new MonsterStats();
        try {
            FieldCopyUtil.setFields(this, copy);
        } catch (Exception e) {
            e.printStackTrace();
            try {
                Thread.sleep(10000);
            } catch (Exception ex) {

            }

        }

        return copy;
    }

    // FieldCopyUtil src: http://www.codesenior.com/en/tutorial/Java-Copy-Fields-From-One-Object-to-Another-Object-with-Reflection
    private static class FieldCopyUtil { // thanks to Codesenior dev team
        private static void setFields(Object from, Object to) {
            Field[] fields = from.getClass().getDeclaredFields();
            for (Field field : fields) {
                try {
                    Field fieldFrom = from.getClass().getDeclaredField(field.getName());
                    Object value = fieldFrom.get(from);
                    to.getClass().getDeclaredField(field.getName()).set(to, value);

                } catch (IllegalAccessException e) {
                    e.printStackTrace();
                } catch (NoSuchFieldException e) {
                    e.printStackTrace();
                }
            }
        }
    }
}
