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

import org.gms.client.Client;
import org.gms.provider.Data;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.DataTool;
import org.gms.provider.wz.WZFiles;
import org.gms.server.ShopFactory;
import org.gms.server.maps.MapObjectType;
import org.gms.util.PacketCreator;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class NPC extends AbstractLoadedLife {
    // 2026-12-17 NPC 对话提速：storebank/trunk 标志来自 Npc.wz，是静态数据，
    // 但原实现每次点击都 DataProviderFactory.getDataProvider(NPC).getData(id+".img")
    // 重新打开并解析 WZ（真机实测单次 ~500ms）。按 npcId 缓存，首次查一次，之后命中内存。
    private static final Map<Integer, Boolean> STOREBANK_CACHE = new ConcurrentHashMap<>();
    private static final Map<Integer, Boolean> TRUNK_CACHE = new ConcurrentHashMap<>();
    private final NPCStats stats;

    public NPC(int id, NPCStats stats) {
        super(id);
        this.stats = stats;
    }

    public boolean hasShop() {
        return ShopFactory.getInstance().getShopForNPC(getId()) != null;
    }

    public void sendShop(Client c) {
        ShopFactory.getInstance().getShopForNPC(getId()).sendShop(c);
    }

    // 雇佣商店/卖场设置 NPC（WZ info/storebank=1，如 Fredrick 9030000）
    public boolean hasStoreBank() {
        Boolean cached = STOREBANK_CACHE.get(getId());
        if (cached != null) {
            return cached;
        }
        DataProvider npc = DataProviderFactory.getDataProvider(WZFiles.NPC);
        Data npcData = npc.getData(getId() + ".img");
        boolean result = npcData != null && DataTool.getIntConvert("info/storebank", npcData, 0) == 1;
        STOREBANK_CACHE.put(getId(), result);
        return result;
    }

    // 仓库 NPC（WZ info/trunkGet 或 info/trunkPut 存在，如 9030100）
    public boolean hasTrunk() {
        Boolean cached = TRUNK_CACHE.get(getId());
        if (cached != null) {
            return cached;
        }
        DataProvider npc = DataProviderFactory.getDataProvider(WZFiles.NPC);
        Data npcData = npc.getData(getId() + ".img");
        boolean result = npcData != null && (DataTool.getIntConvert("info/trunkGet", npcData, 0) > 0
                || DataTool.getIntConvert("info/trunkPut", npcData, 0) > 0);
        TRUNK_CACHE.put(getId(), result);
        return result;
    }

    public boolean conditionalAppearance() {
        return NpcVisibility.conditional(getId());
    }

    public boolean visibleTo(org.gms.client.Character viewer) {
        return !conditionalAppearance() || (!isHidden()
                && NpcVisibility.visible(getId(), viewer, java.time.LocalDateTime.now()));
    }

    @Override
    public void sendSpawnData(Client client) {
        if (!visibleTo(client.getPlayer())) return;
        client.sendPacket(PacketCreator.spawnNPC(this));
        client.sendPacket(PacketCreator.spawnNPCRequestController(this, true));
    }

    @Override
    public void sendDestroyData(Client client) {
        client.sendPacket(PacketCreator.removeNPCController(getObjectId()));
        client.sendPacket(PacketCreator.removeNPC(getObjectId()));
    }

    @Override
    public MapObjectType getType() {
        return MapObjectType.NPC;
    }

    public String getName() {
        return stats.getName();
    }
}
