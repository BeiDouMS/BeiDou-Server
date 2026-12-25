package org.gms.service;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryWrapper;
import com.mybatisflex.core.row.Row;
import lombok.AllArgsConstructor;
import org.gms.client.Character;
import org.gms.client.inventory.*;
import org.gms.dao.entity.CharactersDO;
import org.gms.dao.entity.InventoryequipmentDO;
import org.gms.dao.entity.InventoryitemsDO;
import org.gms.dao.entity.PetignoresDO;
import org.gms.dao.mapper.*;
import org.gms.exception.BizException;
import org.gms.model.dto.*;
import org.gms.net.server.Server;
import org.gms.net.server.world.World;
import org.gms.server.ItemInformationProvider;
import org.gms.util.CashIdGenerator;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.gms.util.RequireUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

import static com.mybatisflex.core.query.QueryMethods.distinct;
import static org.gms.dao.entity.table.CharactersDOTableDef.CHARACTERS_D_O;
import static org.gms.dao.entity.table.InventoryequipmentDOTableDef.INVENTORYEQUIPMENT_D_O;
import static org.gms.dao.entity.table.InventoryitemsDOTableDef.INVENTORYITEMS_D_O;
import static org.gms.dao.entity.table.PetignoresDOTableDef.PETIGNORES_D_O;

@Transactional
@Service
@AllArgsConstructor
public class InventoryService {
    private final InventoryitemsMapper inventoryitemsMapper;
    private final InventoryequipmentMapper inventoryequipmentMapper;
    private final RingsMapper ringsMapper;
    private final PetsMapper petsMapper;
    private final PetignoresMapper petignoresMapper;
    private final ItemStoreMapper itemStoreMapper;

    public List<InventoryTypeRtnDTO> getInventoryTypeList() {
        List<InventoryTypeRtnDTO> list = new ArrayList<>();
        for (InventoryType value : InventoryType.values()) {
            list.add(InventoryTypeRtnDTO.builder().inventoryType(value.getType()).name(value.getName()).build());
        }
        return list;
    }

    public Page<InventorySearchReqDTO> getCharacterList(InventorySearchReqDTO data) {
        QueryWrapper queryWrapper = QueryWrapper.create()
                .select(distinct(CHARACTERS_D_O.ID, CHARACTERS_D_O.NAME, CHARACTERS_D_O.ACCOUNTID))
                .from(INVENTORYITEMS_D_O.as("i"))
                .leftJoin(CHARACTERS_D_O.as("c")).on(INVENTORYITEMS_D_O.CHARACTERID.eq(CHARACTERS_D_O.ID))
                .where(INVENTORYITEMS_D_O.TYPE.eq(ItemFactory.INVENTORY.getValue()));
        if (data.getCharacterId() != null) queryWrapper.and(CHARACTERS_D_O.ID.eq(data.getCharacterId()));
        if (!RequireUtil.isEmpty(data.getCharacterName()))
            queryWrapper.and(CHARACTERS_D_O.NAME.like(data.getCharacterName()));
        Page<CharactersDO> paginate = inventoryitemsMapper.paginateAs(data.getPageNo(), data.getPageSize(), queryWrapper, CharactersDO.class);
        return new Page<>(
                paginate.getRecords().stream()
                        // 删除角色，但是没有删除背包这里查会出现空指针
                        .filter(Objects::nonNull)
                        .map(record -> {
                            InventorySearchReqDTO dto = new InventorySearchReqDTO();
                            dto.setCharacterId(record.getId());
                            dto.setCharacterName(record.getName());
                            Character character = getCharacterById(record.getId());
                            dto.setOnlineStatus(character != null);
                            return dto;
                        })
                        .toList(),
                paginate.getPageNumber(),
                paginate.getPageSize(),
                paginate.getTotalRow()
        );
    }

    public List<InventorySearchRtnDTO> getInventoryList(InventorySearchReqDTO data) {
        RequireUtil.requireNotNull(data.getInventoryType(), I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_EMPTY", "inventoryType"));
        RequireUtil.requireNotNull(data.getCharacterId(), I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_EMPTY", "characterId"));
        InventoryType inventoryType = InventoryType.getByType(data.getInventoryType());
        RequireUtil.requireNotNull(inventoryType, I18nUtil.getExceptionMessage("UNKNOWN_PARAMETER_VALUE", "inventoryType", data.getInventoryType()));
        List<Row> results = inventoryitemsMapper.selectListByQueryAs(QueryWrapper.create()
                .select(INVENTORYITEMS_D_O.ALL_COLUMNS, INVENTORYEQUIPMENT_D_O.ALL_COLUMNS)
                .from(INVENTORYITEMS_D_O.as("i"))
                .leftJoin(INVENTORYEQUIPMENT_D_O.as("e")).on(INVENTORYITEMS_D_O.INVENTORYITEMID.eq(INVENTORYEQUIPMENT_D_O.INVENTORYITEMID))
                // 只查询指定栏目
                .where(INVENTORYITEMS_D_O.INVENTORYTYPE.eq(data.getInventoryType()))
                // 只查询背包
                .and(INVENTORYITEMS_D_O.TYPE.eq(ItemFactory.INVENTORY.getValue()))
                .and(INVENTORYITEMS_D_O.CHARACTERID.eq(data.getCharacterId())), Row.class);
        List<InventorySearchRtnDTO> rtnDTOList = new ArrayList<>();
        Set<Character> characterSet = new HashSet<>();
        for (Row obj : results) {
            int characterId = obj.getInt("characterid");
            Character character = getCharacterById(characterId);
            // 过滤在线玩家
            if (character == null) {
                rtnDTOList.add(buildByDb(obj));
            } else {
                characterSet.add(character);
            }
        }
        // 整合在线玩家数据
        for (Character character : characterSet) {
            rtnDTOList.addAll(buildByOnline(character, inventoryType));
        }
        return rtnDTOList;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteInventoryByCharacterId(int cid) {
        QueryWrapper itemQueryWrapper = QueryWrapper.create().where(INVENTORYITEMS_D_O.CHARACTERID.eq(cid));
        List<InventoryitemsDO> inventoryItemsDOS = inventoryitemsMapper.selectListByQuery(itemQueryWrapper);
        List<Long> inventoryItemIds = inventoryItemsDOS.stream().map(InventoryitemsDO::getInventoryitemid).toList();
        if (inventoryItemIds.isEmpty()) {
            return;
        }
        List<Integer> petIds = inventoryItemsDOS.stream()
                .map(InventoryitemsDO::getPetid)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (!petIds.isEmpty()) {
            petsMapper.deleteBatchByIds(petIds);
            petIds.forEach(CashIdGenerator::freeCashId);
        }

        QueryWrapper equipmentQueryWrapper = QueryWrapper.create().where(INVENTORYEQUIPMENT_D_O.INVENTORYITEMID.in(inventoryItemIds));
        List<InventoryequipmentDO> inventoryEquipmentDOS = inventoryequipmentMapper.selectListByQuery(equipmentQueryWrapper);
        List<Integer> ringIds = inventoryEquipmentDOS.stream()
                .map(InventoryequipmentDO::getRingid)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (!ringIds.isEmpty()) {
            ringsMapper.deleteBatchByIds(ringIds);
            ringIds.forEach(CashIdGenerator::freeCashId);
        }
        inventoryequipmentMapper.deleteByQuery(equipmentQueryWrapper);
        inventoryitemsMapper.deleteByQuery(itemQueryWrapper);
    }

    private Character getCharacterById(int characterId) {
        for (World world : Server.getInstance().getWorlds()) {
            Optional<Character> characterOptional = world.getPlayerStorage().getAllCharacters().stream()
                    .filter(c -> Objects.equals(c.getId(), characterId))
                    .findFirst();
            if (characterOptional.isPresent()) {
                return characterOptional.get();
            }
        }
        return null;
    }

    private InventorySearchRtnDTO buildByDb(Row obj) {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        InventorySearchRtnDTO rtnDTO = InventorySearchRtnDTO.builder()
                .id(obj.getLong("inventoryitemid"))
                .itemType(obj.getInt("type"))
                .characterId(obj.getInt("characterid"))
                .itemId(obj.getInt("itemid"))
                .inventoryType(obj.getByte("inventorytype"))
                .position(obj.getShort("position"))
                .quantity(obj.getShort("quantity"))
                .owner(obj.getString("owner"))
                .petId(obj.getInt("petid"))
                .flag(obj.getShort("flag"))
                .expiration(obj.getLong("expiration"))
                .giftFrom(obj.getString("giftFrom"))
                .online(false)
                .itemName(ii.getName(obj.getInt("itemid")))
                .build();
        Long inventoryEquipmentId = obj.getLong("inventoryequipmentid");
        if (inventoryEquipmentId != null) {
            rtnDTO.setEquipment(true);
            rtnDTO.setInventoryEquipment(InventoryEquipRtnDTO.builder()
                    .id(inventoryEquipmentId)
                    .inventoryItemId(obj.getLong("inventoryitemid"))
                    .upgradeSlots(obj.getByte("upgradeslots"))
                    .level(obj.getByte("level"))
                    .attStr(obj.getShort("str"))
                    .attDex(obj.getShort("dex"))
                    .attInt(obj.getShort("int"))
                    .attLuk(obj.getShort("luk"))
                    .hp(obj.getShort("hp"))
                    .mp(obj.getShort("mp"))
                    .pAtk(obj.getShort("watk"))
                    .mAtk(obj.getShort("matk"))
                    .pDef(obj.getShort("wdef"))
                    .mDef(obj.getShort("mdef"))
                    .acc(obj.getShort("acc"))
                    .avoid(obj.getShort("avoid"))
                    .hands(obj.getShort("hands"))
                    .speed(obj.getShort("speed"))
                    .jump(obj.getShort("jump"))
                    .locked(obj.getInt("locked"))
                    .vicious(obj.getShort("vicious"))
                    .itemLevel(obj.getByte("itemlevel"))
                    .itemExp(obj.getInt("itemexp"))
                    .ringId(obj.getInt("ringid"))
                    // 2026-11-25 强化字段：登录/背包 DTO 链路补全（之前这里全缺，导致发包 potential=0）
                    .potential1(obj.getInt("potential1"))
                    .potential2(obj.getInt("potential2"))
                    .potential3(obj.getInt("potential3"))
                    .bonusPotential1(obj.getInt("bonusPotential1"))
                    .bonusPotential2(obj.getInt("bonusPotential2"))
                    .bonusPotential3(obj.getInt("bonusPotential3"))
                    .potState(obj.getByte("potState"))
                    .addState(obj.getByte("addState"))
                    .spark(obj.getInt("spark"))
                    .soul(obj.getInt("soul"))
                    .starForce(obj.getInt("starForce"))
                    .nstr(obj.getShort("nstr")) .ndex(obj.getShort("ndex")) .nint(obj.getShort("nint"))
                    .nluk(obj.getShort("nluk")) .nhp(obj.getShort("nhp")) .nmp(obj.getShort("nmp"))
                    .nwatk(obj.getShort("nwatk")) .nmatk(obj.getShort("nmatk")) .nwdef(obj.getShort("nwdef"))
                    .nmdef(obj.getShort("nmdef")) .nacc(obj.getShort("nacc")) .navoid(obj.getShort("navoid"))
                    .nhands(obj.getShort("nhands")) .nspeed(obj.getShort("nspeed")) .njump(obj.getShort("njump"))
                    .nbossDamage(obj.getShort("nbossDamage")) .nignorePDR(obj.getShort("nignorePDR"))
                    .ntotalDamage(obj.getShort("ntotalDamage")) .nallStat(obj.getShort("nallStat"))
                    // 2026-11-26 突破三件套（DB→DTO）：login 链路之前没读，DB有值发包也为0
                    .limitBreak(obj.getLong("limitBreak")) .addLimitPoint(obj.getLong("addLimitPoint"))
                    .addLimitNum(obj.getInt("addLimitNum"))
                    .build());
        }
        return rtnDTO;
    }

    private List<InventorySearchRtnDTO> buildByOnline(Character character, InventoryType type) {
        Inventory inventory = character.getInventory(type);
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        return inventory.list().stream().map(item -> {
            InventorySearchRtnDTO rtnDTO = InventorySearchRtnDTO.builder()
                    .id(-1L)
                    .itemType(ItemFactory.INVENTORY.getValue())
                    .characterId(character.getId())
                    .itemId(item.getItemId())
                    .inventoryType(type.getType())
                    .position(item.getPosition())
                    .quantity(item.getQuantity())
                    .owner(item.getOwner())
                    .petId(item.getPetId())
                    .flag(item.getFlag())
                    .expiration(item.getExpiration())
                    .giftFrom(item.getGiftFrom())
                    .online(true)
                    .itemName(ii.getName(item.getItemId()))
                    .build();
            if (type.isEquip()) {
                Equip equip = (Equip) item;
                rtnDTO.setEquipment(true);
                rtnDTO.setInventoryEquipment(InventoryEquipRtnDTO.builder()
                        .id(-1L)
                        .inventoryItemId(-1L)
                        .upgradeSlots(equip.getUpgradeSlots())
                        .level(equip.getLevel())
                        .attStr(equip.getStr())
                        .attDex(equip.getDex())
                        .attInt(equip.getInt())
                        .attLuk(equip.getLuk())
                        .hp(equip.getHp())
                        .mp(equip.getMp())
                        .pAtk(equip.getWatk())
                        .mAtk(equip.getMatk())
                        .pDef(equip.getWdef())
                        .mDef(equip.getMdef())
                        .acc(equip.getAcc())
                        .avoid(equip.getAvoid())
                        .hands(equip.getHands())
                        .speed(equip.getSpeed())
                        .jump(equip.getJump())
                        .locked(0)
                        .vicious(equip.getVicious())
                        .itemLevel(equip.getItemLevel())
                        .itemExp(equip.getItemExp())
                        .ringId(equip.getRingId())
                        // 2026-11-25 强化字段（在线对象 → DTO）
                        .potential1(equip.getPotential1()) .potential2(equip.getPotential2()) .potential3(equip.getPotential3())
                        .bonusPotential1(equip.getBonusPotential1()) .bonusPotential2(equip.getBonusPotential2())
                        .bonusPotential3(equip.getBonusPotential3())
                        .potState(equip.getPotState()) .addState(equip.getAddState())
                        .spark((int) equip.getSpark()) .soul((int) equip.getSoul()) .starForce((int) equip.getStarForce())
                        // 2026-11-26 突破三件套（在线对象 → DTO）
                        .limitBreak(equip.getLimitBreak()) .addLimitPoint(equip.getAddLimitPoint())
                        .addLimitNum(equip.getAddLimitNum())
                        .build());
            }
            return rtnDTO;
        }).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateInventory(InventorySearchRtnDTO data) {
        modifyInventoryCheck(data);

        Character character = getCharacterById(data.getCharacterId());
        // 如果当前的玩家在线状态已经发生改变
        boolean isOnlineNow = character != null;
        if (isOnlineNow != data.isOnline()) {
            throw new BizException(I18nUtil.getExceptionMessage("InventoryService.updateInventory.exception1"));
        }
        if (isOnlineNow) {
            updateOnline(data, character);
        } else {
            updateDb(data);
        }
    }

    private void updateOnline(InventorySearchRtnDTO data, Character character) {
        InventoryType type = InventoryType.getByType(data.getInventoryType());
        Inventory inventory = character.getInventory(type);
        Item item = getModifyItemOnline(data, inventory);

        // 仅以下值可修改
        if (data.getQuantity() != null && !type.isEquip()) item.setQuantity(data.getQuantity());
        if (data.getExpiration() != null) item.setExpiration(data.getExpiration());
        InventoryEquipRtnDTO equipment = data.getInventoryEquipment();
        if (type.isEquip() && equipment != null) {
            Equip equip = (Equip) item;
            if (equipment.getUpgradeSlots() != null) equip.setUpgradeSlots(equipment.getUpgradeSlots());
            if (equipment.getLevel() != null) equip.setLevel(equipment.getLevel());
            if (equipment.getAttStr() != null) equip.setStr(equipment.getAttStr());
            if (equipment.getAttDex() != null) equip.setDex(equipment.getAttDex());
            if (equipment.getAttInt() != null) equip.setInt(equipment.getAttInt());
            if (equipment.getAttLuk() != null) equip.setLuk(equipment.getAttLuk());
            if (equipment.getHp() != null) equip.setHp(equipment.getHp());
            if (equipment.getMp() != null) equip.setMp(equipment.getMp());
            if (equipment.getPAtk() != null) equip.setWatk(equipment.getPAtk());
            if (equipment.getMAtk() != null) equip.setMatk(equipment.getMAtk());
            if (equipment.getPDef() != null) equip.setWdef(equipment.getPDef());
            if (equipment.getMDef() != null) equip.setMdef(equipment.getMDef());
            if (equipment.getAcc() != null) equip.setAcc(equipment.getAcc());
            if (equipment.getAvoid() != null) equip.setAvoid(equipment.getAvoid());
            if (equipment.getHands() != null) equip.setHands(equipment.getHands());
            if (equipment.getSpeed() != null) equip.setSpeed(equipment.getSpeed());
            if (equipment.getJump() != null) equip.setJump(equipment.getJump());
            if (equipment.getVicious() != null) equip.setVicious(equipment.getVicious());
        }
        character.sendPacket(PacketCreator.modifyInventory(true, Arrays.asList(new ModifyInventory(3, item), new ModifyInventory(0, item))));
    }

    private void updateDb(InventorySearchRtnDTO data) {
        InventoryitemsDO inventoryitemsDO = getModifyItemOffline(data);
        // 仅以下值可修改
        InventoryType type = InventoryType.getByType(data.getInventoryType());
        if (type.isEquip()) {
            // 修正数量
            if (data.getQuantity() != null && data.getQuantity() != 1) {
                data.setQuantity((short) 1);
            }
            InventoryEquipRtnDTO equipment = data.getInventoryEquipment();
            inventoryequipmentMapper.updateByQuery(InventoryequipmentDO.builder()
                            .upgradeslots(Optional.ofNullable(equipment.getUpgradeSlots()).map(Byte::intValue).orElse(null))
                            .level(Optional.ofNullable(equipment.getLevel()).map(Byte::intValue).orElse(null))
                            .str(Optional.ofNullable(equipment.getAttStr()).map(Short::intValue).orElse(null))
                            .dex(Optional.ofNullable(equipment.getAttDex()).map(Short::intValue).orElse(null))
                            .inte(Optional.ofNullable(equipment.getAttInt()).map(Short::intValue).orElse(null))
                            .luk(Optional.ofNullable(equipment.getAttLuk()).map(Short::intValue).orElse(null))
                            .hp(Optional.ofNullable(equipment.getHp()).map(Short::intValue).orElse(null))
                            .mp(Optional.ofNullable(equipment.getMp()).map(Short::intValue).orElse(null))
                            .watk(Optional.ofNullable(equipment.getPAtk()).map(Short::intValue).orElse(null))
                            .matk(Optional.ofNullable(equipment.getMAtk()).map(Short::intValue).orElse(null))
                            .wdef(Optional.ofNullable(equipment.getPDef()).map(Short::intValue).orElse(null))
                            .mdef(Optional.ofNullable(equipment.getMDef()).map(Short::intValue).orElse(null))
                            .acc(Optional.ofNullable(equipment.getAcc()).map(Short::intValue).orElse(null))
                            .avoid(Optional.ofNullable(equipment.getAvoid()).map(Short::intValue).orElse(null))
                            .hands(Optional.ofNullable(equipment.getHands()).map(Short::intValue).orElse(null))
                            .speed(Optional.ofNullable(equipment.getSpeed()).map(Short::intValue).orElse(null))
                            .jump(Optional.ofNullable(equipment.getJump()).map(Short::intValue).orElse(null))
                            .vicious(Optional.ofNullable(equipment.getVicious()).map(Short::intValue).orElse(null))
                            .build(),
                    QueryWrapper.create().where(INVENTORYEQUIPMENT_D_O.INVENTORYITEMID.eq(inventoryitemsDO.getInventoryitemid())));
        }
        inventoryitemsMapper.update(InventoryitemsDO.builder()
                .inventoryitemid(inventoryitemsDO.getInventoryitemid())
                .quantity(Optional.ofNullable(data.getQuantity()).map(Short::intValue).orElse(null))
                .expiration(data.getExpiration())
                .build());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteInventory(InventorySearchRtnDTO data) {
        modifyInventoryCheck(data);

        Character character = getCharacterById(data.getCharacterId());
        boolean isOnlineNow = character != null;
        // 如果当前的玩家在线状态已经发生改变
        if (isOnlineNow != data.isOnline()) {
            throw new BizException(I18nUtil.getExceptionMessage("InventoryService.deleteInventory.exception1"));
        }
        if (isOnlineNow) {
            InventoryType type = InventoryType.getByType(data.getInventoryType());
            Inventory inventory = character.getInventory(type);
            Item item = getModifyItemOnline(data, inventory);

            //删除相对应的物品
            inventory.removeSlot(item.getPosition());
            character.sendPacket(PacketCreator.modifyInventory(true, Collections.singletonList(new ModifyInventory(3, item))));
        } else {
            InventoryitemsDO inventoryitemsDO = getModifyItemOffline(data);
            inventoryequipmentMapper.deleteByQuery(QueryWrapper.create().where(INVENTORYEQUIPMENT_D_O.INVENTORYITEMID.eq(inventoryitemsDO.getInventoryitemid())));
            inventoryitemsMapper.deleteById(inventoryitemsDO.getInventoryitemid());
        }
    }

    public List<PetignoresDO> getPetIgnoreByPetId(Integer petId) {
        return petignoresMapper.selectListByQuery(QueryWrapper.create().where(PETIGNORES_D_O.PETID.eq(petId)));
    }

        /**
     * 添加宠物忽略物品列表
     *
     * @param petId 宠物 ID
     * @param itemIds 物品 ID 集合，将添加到宠物的忽略列表中
     */
    public void addPetIgnoreItems(Integer petId, Collection<Integer> itemIds) {
        if (petId == null || itemIds == null || itemIds.isEmpty()) {
            return;
        }
        petignoresMapper.insertBatch(itemIds.stream()
                .map(itemId -> PetignoresDO.builder()
                    .petid(petId)
                    .itemid(itemId)
                    .build())
                .collect(Collectors.toList()));
    }

        /**
         * 移除宠物忽略物品列表中的物品
         *
         * @param petId 宠物 ID
         * @param itemIds 物品 ID 集合，将从宠物的忽略列表中移除
         */
        public void removePetIgnoreItems(Integer petId, Collection<Integer> itemIds) {
            if (petId == null || itemIds == null || itemIds.isEmpty()) {
                return;
            }
            petignoresMapper.deleteByQuery(QueryWrapper.create()
                    .where(PETIGNORES_D_O.PETID.eq(petId))
                    .and(PETIGNORES_D_O.ITEMID.in(itemIds)));
        }

        /**
         * 删除宠物相关数据
         * 包括宠物的忽略物品列表和宠物本身的信息
         *
         * @param petId 宠物 ID
         */
        public void deletePetData(Integer petId) {
            if (petId == null) {
                return;
            }
            petignoresMapper.deleteByQuery(QueryWrapper.create().where(PETIGNORES_D_O.PETID.eq(petId)));
            petsMapper.deleteById(Long.valueOf(petId));
        }


    private void modifyInventoryCheck(InventorySearchRtnDTO data) {
        RequireUtil.requireNotNull(data.getItemId(), I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_EMPTY", "itemId"));
        RequireUtil.requireNotNull(data.getInventoryType(), I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_EMPTY", "inventoryType"));
        RequireUtil.requireNotNull(data.getCharacterId(), I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_EMPTY", "characterId"));
        RequireUtil.requireNotNull(data.getPosition(), I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_EMPTY", "position"));
        InventoryType inventoryType = InventoryType.getByType(data.getInventoryType());
        RequireUtil.requireNotNull(inventoryType, I18nUtil.getExceptionMessage("UNKNOWN_PARAMETER_VALUE", "inventoryType", data.getInventoryType()));
    }

    private Item getModifyItemOnline(InventorySearchRtnDTO data, Inventory inventory) {
        Item item = inventory.getItem(data.getPosition());
        RequireUtil.requireNotNull(item, I18nUtil.getExceptionMessage("InventoryService.updateInventory.exception2"));
        if (!Objects.equals(data.getItemId(), item.getItemId())) {
            throw new BizException(I18nUtil.getExceptionMessage("InventoryService.updateInventory.exception2"));
        }
        return item;
    }

    private InventoryitemsDO getModifyItemOffline(InventorySearchRtnDTO data) {
        // 离线管理只能写角色背包，不能按相同槽位误改商店、包裹或其他容器。
        itemStoreMapper.invalidateVersion(ItemFactory.INVENTORY.getValue(), data.getCharacterId());
        QueryWrapper itemQueryWrapper = QueryWrapper.create()
                .where(INVENTORYITEMS_D_O.TYPE.eq(ItemFactory.INVENTORY.getValue()))
                .and(INVENTORYITEMS_D_O.CHARACTERID.eq(data.getCharacterId()))
                .and(INVENTORYITEMS_D_O.ITEMID.eq(data.getItemId()))
                .and(INVENTORYITEMS_D_O.POSITION.eq(data.getPosition()))
                .and(INVENTORYITEMS_D_O.INVENTORYTYPE.eq(data.getInventoryType()));
        InventoryitemsDO inventoryItemsDO = inventoryitemsMapper.selectOneByQuery(itemQueryWrapper);
        RequireUtil.requireNotNull(inventoryItemsDO, I18nUtil.getExceptionMessage("InventoryService.updateInventory.exception2"));
        if (!Objects.equals(data.getItemId(), inventoryItemsDO.getItemid())) {
            throw new BizException(I18nUtil.getExceptionMessage("InventoryService.updateInventory.exception2"));
        }
        return inventoryItemsDO;
    }
}

