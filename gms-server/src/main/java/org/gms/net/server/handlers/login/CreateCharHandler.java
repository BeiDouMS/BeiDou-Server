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
package org.gms.net.server.handlers.login;

import lombok.extern.slf4j.Slf4j;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.creator.MakeCharInfoValidator;
import org.gms.client.creator.JobType;
import org.gms.client.creator.novice.JobTypeCreator;
import org.gms.client.creator.novice.BeginnerCreator;
import org.gms.client.creator.novice.DualBladeCreator;
import org.gms.client.creator.novice.EvanCreator;
import org.gms.client.creator.novice.LegendCreator;
import org.gms.client.creator.novice.NoblesseCreator;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.util.PacketCreator;

@Slf4j
public final class CreateCharHandler extends AbstractPacketHandler {

    static int appearanceJob(int packetJob) {
        // 083 火炮手、古迹猎人、双弩精灵共用冒险家外观，仍需经过默认池及 MakeCharInfo 双重校验。
        return packetJob == JobType.CANNONEER.getType() || packetJob == JobType.PATHFINDER.getType()
                || packetJob == JobType.WIND_ARCHER.getType() ? 1 : packetJob;
    }

    @Override
    public void handlePacket(InPacket p, Client c) {
        String name = p.readString();
        int job = p.readInt();
        int face = p.readInt();

        int hair = p.readInt();
        int hairColor = p.readInt();
        int skinColor = p.readInt();

        int top = p.readInt();
        int bottom = p.readInt();
        int shoes = p.readInt();
        int weapon = p.readInt();
        int gender = p.readByte();

        // 192 模式 job 字段 = 100000 + JobType.type。083 支持 0..5、火炮手 13、古迹猎人 22。
        JobType type192 = JobType.fromPacketJob(job);
        // 职业选择页只是快照，提交时重新读取配置并核对模板。
        if (!CreationAvailability.canCreate(job, type192)) {
            c.sendPacket(PacketCreator.creationUnavailable());
            return;
        }
        if (type192 != null) {
            handle192(c, name, type192, face, hair, hairColor, skinColor, top, bottom, shoes, weapon, gender);
            return;
        }

        int appearance = appearanceJob(job);
        if (!ItemConstants.isNewCharDefaultFace(appearance, gender, face)) {
            log.warn("非法创建角色，使用了非默认参数 职业 {} 性别 {} 脸型 {}", job, gender, face);
            c.sendPacket(PacketCreator.deleteCharResponse(0, 9));
            return;
        }
        if (!ItemConstants.isNewCharDefaultHair(gender, hair)) {
            log.warn("非法创建角色，使用了非默认参数 性别 {} 发型 {}", gender, hair);
            c.sendPacket(PacketCreator.deleteCharResponse(0, 9));
            return;
        }
        if (!ItemConstants.isNewCharDefaultHairColor(hairColor)) {
            log.warn("非法创建角色，使用了非默认参数 发色 {}", hairColor);
            c.sendPacket(PacketCreator.deleteCharResponse(0, 9));
            return;
        }
        if (!ItemConstants.isNewCharDefaultSkinColor(skinColor)) {
            log.warn("非法创建角色，使用了非默认参数 肤色 {}", skinColor);
            c.sendPacket(PacketCreator.deleteCharResponse(0, 9));
            return;
        }
        if (!ItemConstants.isNewCharDefaultTop(appearance, gender, top)) {
            log.warn("非法创建角色，使用了非默认参数 职业 {} 性别 {} 衣服 {}", job, gender, top);
            c.sendPacket(PacketCreator.deleteCharResponse(0, 9));
            return;
        }
        if (!ItemConstants.isNewCharDefaultBottom(appearance, gender, bottom)) {
            log.warn("非法创建角色，使用了非默认参数 职业 {} 性别 {} 裙裤 {}", job, gender, bottom);
            c.sendPacket(PacketCreator.deleteCharResponse(0, 9));
            return;
        }
        if (!ItemConstants.isNewCharDefaultShoes(appearance, shoes)) {
            log.warn("非法创建角色，使用了非默认参数 职业 {} 鞋子 {}", job, shoes);
            c.sendPacket(PacketCreator.deleteCharResponse(0, 9));
            return;
        }
        if (!ItemConstants.isNewCharDefaultWeapon(appearance, weapon)) {
            log.warn("非法创建角色，使用了非默认参数 职业 {} 武器 {}", job, weapon);
            c.sendPacket(PacketCreator.deleteCharResponse(0, 9));
            return;
        }

        int status;
        switch (job) {
            case 0:
                status = NoblesseCreator.createCharacter(c, name, face, hair + hairColor, skinColor,
                        top, bottom, shoes, weapon, gender);
                break;
            case 1:
                status = BeginnerCreator.createCharacter(c, name, face, hair + hairColor, skinColor,
                        top, bottom, shoes, weapon, gender);
                break;
            case 2:
                status = LegendCreator.createCharacter(c, name, face, hair + hairColor, skinColor,
                        top, bottom, shoes, weapon, gender);
                break;
            case 3:
                status = EvanCreator.createCharacter(c, name, face, hair + hairColor, skinColor,
                        top, bottom, shoes, weapon, gender);
                break;
            case 4:
                status = DualBladeCreator.createCharacter(c, name, face, hair + hairColor, skinColor,
                        top, bottom, shoes, weapon, gender);
                break;
            case 5, 13, 22:
                // 这三组与 192 使用相同的编号和出生规格，但不能跳过上面的 083 外观校验。
                status = JobTypeCreator.createCharacter(c, name, JobType.getByType(job), face, hair + hairColor,
                        skinColor, top, bottom, shoes, weapon, gender);
                break;
            default:
                c.sendPacket(PacketCreator.deleteCharResponse(0, 9));
                return;
        }

        if (status != 0) {
            rejectCreation(c, name, status);
        }
    }

    private static void rejectCreation(Client c, String name, int status) {
        // -1 也可能是禁用字、格式或改名预留。只有查到同名角色才能回送 0x0D 的占用结果。
        if (status == -1 && Character.getIdByName(name) > 0) {
            c.sendPacket(PacketCreator.charNameResponse(name, true));
        } else {
            c.sendPacket(PacketCreator.deleteCharResponse(0, 9));
        }
    }

    /**
     * [192 整链] 192 模式建角：type code 已由 JobType.fromPacketJob 解析。
     * 外观校验只保留通用不变量（发色/肤色 + 装备 id 非负），职业专属默认外观白名单
     * 是 083 语义，192 客户端发的 30 职业外观 id 不在其中，故不套用。
     */
    private void handle192(Client c, String name, JobType type, int face, int hair, int hairColor,
                           int skinColor, int top, int bottom, int shoes, int weapon, int gender) {
        // 只保留真正通用的不变量：外观/装备 id 非负。
        // 不套用 ItemConstants.isNewCharDefault* / MakeCharInfo 的 083 WZ 池——
        // 192 客户端发的 30 职业外观 id 不在这些 083 白名单内（与 job3/4 死锁同类），
        // 否则 30 职业会全部被误拒。
        if (face < 0 || hair < 0 || hairColor < 0 || skinColor < 0
                || top < 0 || bottom < 0 || shoes < 0 || weapon < 0
                || gender < 0 || gender > 1) {
            log.warn("非法创建角色(192)，外观/装备 id 非法 职业 {} 性别 {}", type.getType(), gender);
            c.sendPacket(PacketCreator.deleteCharResponse(0, 9));
            return;
        }

        // 192 外观 id 不在 s9 的 083 MakeCharInfo 池内，标记 validator 跳过 083 池校验；
        // try/finally 保证标记不泄漏到后续 083 建角请求。
        MakeCharInfoValidator.begin192();
        int status;
        try {
            status = JobTypeCreator.createCharacter(c, name, type, face, hair + hairColor,
                    skinColor, top, bottom, shoes, weapon, gender);
        } finally {
            MakeCharInfoValidator.end192();
        }

        if (status != 0) {
            rejectCreation(c, name, status);
        }
    }
}