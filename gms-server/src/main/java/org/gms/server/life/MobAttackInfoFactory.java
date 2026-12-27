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
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.DataTool;
import org.gms.provider.wz.WZFiles;
import org.gms.util.StringUtil;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

/**
 * @author Danny (Leifde)
 */
public class MobAttackInfoFactory {
    private static final Map<String, MobAttackInfo> mobAttacks = new HashMap<>();
    private static final DataProvider dataSource = DataProviderFactory.getDataProvider(WZFiles.MOB);

    // 本体的同序号攻击优先。缺省时沿 info/link 继承，与 LifeFactory 的出招数据一致。
    static Data findAttackData(int id, int attack, IntFunction<Data> load) {
        Set<Integer> seen = new HashSet<>();
        while (id > 0 && seen.size() < 16 && seen.add(id)) {
            Data mob = load.apply(id);
            if (mob == null) {
                return null;
            }
            Data info = mob.getChildByPath("attack" + (attack + 1) + "/info");
            if (info != null) {
                return info;
            }
            id = DataTool.getIntConvert("info/link", mob, DataTool.getIntConvert("link", mob, 0));
        }
        return null;
    }

    public static MobAttackInfo getMobAttackInfo(Monster mob, int attack) {
        String key = mob.getId() + ":" + attack;
        synchronized (mobAttacks) {
            if (mobAttacks.containsKey(key)) {
                return mobAttacks.get(key);
            }
            Data data = findAttackData(mob.getId(), attack,
                    id -> dataSource.getData(StringUtil.getLeftPaddedStr(id + ".img", '0', 11)));
            MobAttackInfo ret = null;
            if (data != null) {
                ret = new MobAttackInfo(mob.getId(), attack);
                ret.setDeadlyAttack(DataTool.getIntConvert("deadlyAttack", data, 0) > 0);
                ret.setMpBurn(DataTool.getInt("mpBurn", data, 0));
                ret.setDiseaseSkill(DataTool.getInt("disease", data, 0));
                ret.setDiseaseLevel(DataTool.getInt("level", data, 0));
                ret.setMpCon(DataTool.getInt("conMP", data, 0));
            }
            mobAttacks.put(key, ret);
            return ret;
        }
    }
}
