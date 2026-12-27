package org.gms.service;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.alibaba.fastjson2.TypeReference;
import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryWrapper;
import com.mybatisflex.core.query.RawQueryColumn;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.client.inventory.PetPickupRules;
import org.gms.config.GameConfig;
import org.gms.dao.entity.GameConfigDO;
import org.gms.dao.entity.LangResourcesDO;
import org.gms.dao.mapper.GameConfigMapper;
import org.gms.exception.BizException;
import org.gms.model.dto.ConfigTypeDTO;
import org.gms.model.dto.GameConfigReqDTO;
import org.gms.net.server.Server;
import org.gms.property.ServiceProperty;
import org.gms.util.I18nUtil;
import org.gms.util.RequireUtil;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;

import java.io.StringWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import java.util.*;
import java.util.stream.Collector;
import java.util.stream.Collectors;

import static com.mybatisflex.core.query.QueryMethods.distinct;
import static org.gms.dao.entity.table.GameConfigDOTableDef.GAME_CONFIG_D_O;
import static org.gms.dao.entity.table.LangResourcesDOTableDef.LANG_RESOURCES_D_O;

@Service
@AllArgsConstructor
@Slf4j
public class ConfigService {
    private final GameConfigMapper gameConfigMapper;
    private final ServiceProperty serviceProperty;
    private final LangResourceService langResourceService;

    public List<GameConfigDO> loadGameConfigs() {
        // BossDropSettings owns its own immutable, transactionally published snapshot.
        return gameConfigMapper.selectAll().stream()
                .filter(row -> !BossDropSettings.TYPE.equalsIgnoreCase(row.getConfigType())).toList();
    }

    public ConfigTypeDTO getConfigTypeList() {
        List<GameConfigDO> typeDOList = gameConfigMapper.selectListByQuery(QueryWrapper.create().select(distinct(GAME_CONFIG_D_O.CONFIG_TYPE))
                .where(GAME_CONFIG_D_O.CONFIG_TYPE.ne(BossDropSettings.TYPE)));
        List<GameConfigDO> subTypeDOList = gameConfigMapper.selectListByQuery(QueryWrapper.create().select(distinct(GAME_CONFIG_D_O.CONFIG_SUB_TYPE))
                .where(GAME_CONFIG_D_O.CONFIG_TYPE.ne(BossDropSettings.TYPE)));
        return ConfigTypeDTO.builder()
                .types(typeDOList.stream().map(GameConfigDO::getConfigType).toList())
                .subTypes(subTypeDOList.stream().map(GameConfigDO::getConfigSubType).toList())
                .build();
    }

    public Page<GameConfigDO> getConfigList(GameConfigReqDTO condition) {
        return gameConfigMapper.paginate(condition.getPageNo(), condition.getPageSize(), buildConfigListQuery(condition));
    }

    QueryWrapper buildConfigListQuery(GameConfigReqDTO condition) {
        // 优先取 lang_resources 当前语言文案；未录入 i18n 或为空串时回退到 game_config.config_desc
        QueryWrapper queryWrapper = QueryWrapper.create()
                .select(GAME_CONFIG_D_O.ID, GAME_CONFIG_D_O.CONFIG_CODE, GAME_CONFIG_D_O.CONFIG_CLAZZ,
                        GAME_CONFIG_D_O.CONFIG_TYPE, GAME_CONFIG_D_O.CONFIG_SUB_TYPE, GAME_CONFIG_D_O.CONFIG_VALUE,
                        new RawQueryColumn("COALESCE(NULLIF(lang_resources.lang_value, ''), game_config.config_desc)").as("config_desc"))
                .from(GAME_CONFIG_D_O)
                .leftJoin(LANG_RESOURCES_D_O).on(LANG_RESOURCES_D_O.LANG_CODE.eq(GAME_CONFIG_D_O.CONFIG_CODE)
                        .and(LANG_RESOURCES_D_O.LANG_TYPE.eq(serviceProperty.getLanguage()))
                        .and(LANG_RESOURCES_D_O.LANG_BASE.eq("game_config")))
                .where(GAME_CONFIG_D_O.CONFIG_TYPE.ne(BossDropSettings.TYPE));
        if (!RequireUtil.isEmpty(condition.getType()))
            queryWrapper.and(GAME_CONFIG_D_O.CONFIG_TYPE.eq(condition.getType()));
        if (!RequireUtil.isEmpty(condition.getSubType()))
            queryWrapper.and(GAME_CONFIG_D_O.CONFIG_SUB_TYPE.eq(condition.getSubType()));
        if (!RequireUtil.isEmpty(condition.getFilter())) {
            queryWrapper.and(GAME_CONFIG_D_O.CONFIG_CODE.like(condition.getFilter())
                    .or(LANG_RESOURCES_D_O.LANG_VALUE.like(condition.getFilter()))
                    .or(GAME_CONFIG_D_O.CONFIG_DESC.like(condition.getFilter())));
        }
        return queryWrapper;
    }

    @Transactional(rollbackFor = Exception.class)
    public void addConfig(GameConfigDO condition) {
        BossDropSettings.guardGeneralConfig(condition);
        requireValidValue(condition.getConfigClazz(), condition.getConfigValue());
        PetPickupRules.validate(condition.getConfigType(), condition.getConfigCode(), condition.getConfigValue());
        RequireUtil.requireNotEmpty(condition.getConfigType(), I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_EMPTY", "configType"));
        RequireUtil.requireNotEmpty(condition.getConfigSubType(), I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_EMPTY", "configSubType"));
        RequireUtil.requireNotEmpty(condition.getConfigCode(), I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_EMPTY", "configCode"));
        RequireUtil.requireNotEmpty(condition.getConfigValue(), I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_EMPTY", "configValue"));
        QueryWrapper queryWrapper = QueryWrapper.create()
                .where(GAME_CONFIG_D_O.CONFIG_TYPE.eq(condition.getConfigType()))
                .and(GAME_CONFIG_D_O.CONFIG_CODE.eq(condition.getConfigCode()));
        if ("world".equals(condition.getConfigType())) {
            queryWrapper.and(GAME_CONFIG_D_O.CONFIG_SUB_TYPE.eq(condition.getConfigSubType()));
        }
        List<GameConfigDO> gameConfigDOList = gameConfigMapper.selectListByQuery(queryWrapper);
        RequireUtil.requireTrue(gameConfigDOList.isEmpty(), I18nUtil.getExceptionMessage("ConfigService.addConfig.exception1"));
        String desc = condition.getConfigDesc() == null ? "" : condition.getConfigDesc().trim();
        langResourceService.insertOrUpdateI18n(LangResourcesDO.builder()
                .langBase("game_config")
                .langCode(condition.getConfigCode())
                .langType(serviceProperty.getLanguage())
                .langValue(desc)
                .build());
        condition.setId(null);
        condition.setConfigDesc(desc);
        condition.setUpdateTime(new Date());
        gameConfigMapper.insertSelective(condition);
        applyConfig(condition, () -> GameConfig.add(condition));
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateConfig(GameConfigDO condition) {
        RequireUtil.requireNotNull(condition.getId(), I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_NULL", "id"));
        RequireUtil.requireNotEmpty(condition.getConfigValue(), I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_EMPTY", "configValue"));
        GameConfigDO gameConfigDO = gameConfigMapper.selectOneById(condition.getId());
        if (gameConfigDO == null) throw new BizException(I18nUtil.getExceptionMessage("adminweb.invalid"));
        BossDropSettings.guardGeneralConfig(gameConfigDO);
        requireValidValue(gameConfigDO.getConfigClazz(), condition.getConfigValue());
        PetPickupRules.validate(gameConfigDO.getConfigType(), gameConfigDO.getConfigCode(), condition.getConfigValue());
        GameConfigDO.GameConfigDOBuilder updateBuilder = GameConfigDO.builder()
                .id(condition.getId())
                .configValue(condition.getConfigValue())
                .updateTime(new Date());
        if (condition.getConfigDesc() != null) {
            String desc = condition.getConfigDesc().trim();
            langResourceService.insertOrUpdateI18n(LangResourcesDO.builder()
                    .langBase("game_config")
                    .langCode(gameConfigDO.getConfigCode())
                    .langType(serviceProperty.getLanguage())
                    .langValue(desc)
                    .build());
            updateBuilder.configDesc(desc);
            gameConfigDO.setConfigDesc(desc);
        }
        gameConfigMapper.update(updateBuilder.build());
        gameConfigDO.setConfigValue(condition.getConfigValue());
        applyConfig(gameConfigDO, () -> GameConfig.update(gameConfigDO));
    }

    private static void applyConfig(GameConfigDO row, Runnable update) {
        boolean petRules = PetPickupRules.manages(row.getConfigType(), row.getConfigCode());
        Runnable apply = petRules ? () -> PetPickupRules.publish(update) : update;
        if ((petRules || "allow_steal_quest_item".equals(row.getConfigCode()))
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() {
                    apply.run();
                }
            });
        } else {
            apply.run();
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteConfig(Long id) {
        RequireUtil.requireNotNull(id, I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_NULL", "id"));
        GameConfigDO gameConfigDO = gameConfigMapper.selectOneById(id);
        BossDropSettings.guardGeneralConfig(gameConfigDO);
        langResourceService.deleteI18n(LangResourcesDO.builder()
                .langBase("game_config")
                .langCode(gameConfigDO.getConfigCode())
                // 所有i18n都要删掉
//                .langType(serviceProperty.getLanguage())
                .build());
        gameConfigMapper.deleteById(id);
        applyConfig(gameConfigDO, () -> GameConfig.remove(gameConfigDO));
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteConfigList(List<Long> ids) {
        RequireUtil.requireNotEmpty(ids, I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_EMPTY", "ids"));
        ids.forEach(this::deleteConfig);
    }

    @Transactional(rollbackFor = Exception.class)
    public int importYml(MultipartFile file) {
        String filename = file.getOriginalFilename();
        RequireUtil.requireNotEmpty(filename, I18nUtil.getExceptionMessage("PARAMETER_SHOULD_NOT_EMPTY", "file"));
        RequireUtil.requireTrue(filename.endsWith(".yml") || filename.endsWith(".yaml"), I18nUtil.getExceptionMessage("UNSUPPORTED_TYPE") + ": " + filename);
        if (file.isEmpty() || file.getSize() > 2 * 1024 * 1024) {
            throw new BizException(I18nUtil.getExceptionMessage("FILE_PARSE_ERROR"));
        }
        try (var input = file.getInputStream()) {
            var options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            options.setMaxAliasesForCollections(0);
            options.setCodePointLimit(2 * 1024 * 1024);
            Yaml yaml = new Yaml(new SafeConstructor(options));
            Map<String, Object> property = yaml.load(input);
            JSONObject gmsProperty = JSONObject.parse(JSONObject.toJSONString(property.get("gms")));
            JSONArray worlds = gmsProperty.getJSONObject("world").getJSONArray("worlds");
            JSONObject server = gmsProperty.getJSONObject("server");

            var types = new HashMap<String, String>();
            for (GameConfigDO row : loadGameConfigs()) {
                String group = "world".equals(row.getConfigType()) ? "world/" + row.getConfigSubType() : row.getConfigType();
                types.put(group + "/" + row.getConfigCode().toLowerCase(Locale.ROOT), row.getConfigClazz());
            }
            int matched = 0;
            for (int i = 0; i < worlds.size(); i++) {
                JSONObject world = worlds.getJSONObject(i);
                // Empty slots preserve sparse world IDs. A non-empty world must match the target schema.
                if (world.isEmpty()) continue;
                for (Map.Entry<String, Object> entry : world.entrySet()) {
                    String configCode = entry.getKey().toLowerCase(Locale.ROOT);
                    configCode = replaceWithEquals(configCode, new String[]{"why_am_i_recommended", "recommend_message"},
                            new String[]{"channels", "channel_size"});
                    String original = entry.getKey().toLowerCase(Locale.ROOT);
                    if (types.containsKey("world/" + i + "/" + original)) configCode = original;
                    var text = String.valueOf(parseObject(entry.getValue()));
                    requireValidValue(types.get("world/" + i + "/" + configCode), text);
                    matched += gameConfigMapper.importWorldValue(String.valueOf(i), configCode, text);
                }
            }
            for (Map.Entry<String, Object> entry : server.entrySet()) {
                String configCode = entry.getKey().toLowerCase(Locale.ROOT);
                configCode = replaceWithEquals(configCode, new String[]{"wldlist_size", "max_world_size"},
                        new String[]{"channel_size", "max_channel_size"}, new String[]{"channel_load", "channel_capacity"},
                        new String[]{"host", "wan_host"}, new String[]{"lanhost", "lan_host"},
                        new String[]{"use_debug_show_rcvd_mvlife", "use_debug_show_life_move"});
                configCode = replaceWithContains(configCode, new String[]{"use_maxrange", "use_max_range"},
                        new String[]{"charslot", "chr_slot"}, new String[]{"multiclient", "multi_client"},
                        new String[]{"keyset", "key_set"}, new String[]{"eqpexp", "eqp_exp"},
                        new String[]{"autoassign", "auto_assign"}, new String[]{"autoban", "auto_ban"},
                        new String[]{"openshop", "open_shop"}, new String[]{"shopitemsold", "shop_item_sold"},
                        new String[]{"cashshop", "cash_shop"}, new String[]{"atkup", "atk_up"},
                        new String[]{"unitprice", "unit_price"}, new String[]{"buffstat", "buff_stat"},
                        new String[]{"autoaggro", "auto_aggro"}, new String[]{"chscroll", "chaos_scroll"},
                        new String[]{"skillset", "skill_set"}, new String[]{"equipmnt", "equipment"},
                        new String[]{"lvlup", "level_up"}, new String[]{"levelup", "level_up"},
                        new String[]{"extraheal", "extra_heal"}, new String[]{"autopot", "auto_pot"},
                        new String[]{"autohp", "auto_hp"}, new String[]{"automp", "auto_mp"});

                Object configValue = parseObject(entry.getValue());
                if ("npcs_scriptable".equalsIgnoreCase(entry.getKey())) {
                    configValue = JSONObject.toJSONString(entry.getValue());
                }
                String original = entry.getKey().toLowerCase(Locale.ROOT);
                if (types.containsKey("server/" + original)) configCode = original;
                requireValidValue(types.get("server/" + configCode), String.valueOf(configValue));
                PetPickupRules.validate("server", configCode, String.valueOf(configValue));
                matched += gameConfigMapper.importServerValue(configCode, String.valueOf(configValue));
            }
            if (matched == 0) throw new IllegalArgumentException();
        } catch (Exception e) {
            // YAML parser and SQL exception messages can contain private configuration values.
            log.warn("Game configuration import rejected ({})", e.getClass().getSimpleName());
            throw new BizException(I18nUtil.getExceptionMessage("FILE_PARSE_ERROR"));
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                Thread.startVirtualThread(Server.getInstance().shutdown(true));
            }
        });
        // 返回成功的数量
        return 1;
    }

    static void requireValidValue(String type, String value) {
        try {
            if (type == null || value == null) throw new IllegalArgumentException();
            switch (type) {
                case "java.lang.Byte" -> Byte.parseByte(value);
                case "java.lang.Short" -> Short.parseShort(value);
                case "java.lang.Integer" -> Integer.parseInt(value);
                case "java.lang.Long" -> Long.parseLong(value);
                case "java.lang.Float" -> {
                    if (!Float.isFinite(Float.parseFloat(value))) throw new IllegalArgumentException();
                }
                case "java.lang.Double" -> {
                    if (!Double.isFinite(Double.parseDouble(value))) throw new IllegalArgumentException();
                }
                case "java.lang.Boolean" -> {
                    if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) throw new IllegalArgumentException();
                }
                case "java.util.Map" -> {
                    var map = JSONObject.parseObject(value);
                    if (map == null) throw new IllegalArgumentException();
                    map.keySet().forEach(Integer::parseInt);
                }
                case "java.lang.String" -> { }
                default -> throw new IllegalArgumentException();
            }
        } catch (RuntimeException ex) {
            throw new BizException(I18nUtil.getExceptionMessage("adminweb.invalid"));
        }
    }

    private Object parseObject(Object obj) {
        String typeName = obj.getClass().getTypeName();
        // 为避免科学计数，进行格式化输出，以double为标准最多精确到16位
        if ("java.lang.Float".equals(typeName) || "java.lang.Double".equals(typeName)) {
            return new BigDecimal(obj.toString()).toPlainString();
        }
        return obj;
    }

    private String replaceWithEquals(String src, String[]... fts) {
        for (String[] ft : fts) {
            if (ft[0].equals(src)) {
                src = ft[1];
                break;
            }
        }
        return src;
    }

    private String replaceWithContains(String src, String[]... fts) {
        for (String[] ft : fts) {
            if (src.contains(ft[0])) {
                src = src.replace(ft[0], ft[1]);
            }
        }
        return src;
    }

    public ResponseEntity<Resource> exportYml() {
        List<GameConfigDO> gameConfigDOS = loadGameConfigs();
        // 转成yml格式
        Map<String, List<GameConfigDO>> worldCollect = gameConfigDOS.stream().filter(config -> "world".equals(config.getConfigType()))
                .collect(Collectors.groupingBy(GameConfigDO::getConfigSubType));
        List<Map<String, Object>> worldList = new ArrayList<>();
        for (Map.Entry<String, List<GameConfigDO>> entry : worldCollect.entrySet()) {
            // importYml uses list indexes as world IDs. Keep gaps when a world has been removed.
            int worldId = Integer.parseInt(entry.getKey());
            if (worldId < 0 || worldId > 255) throw new BizException(I18nUtil.getExceptionMessage("FILE_CREATE_ERROR"));
            while (worldList.size() <= worldId) worldList.add(new LinkedHashMap<>());
            worldList.set(worldId, entry.getValue().stream().collect(toMap()));
        }
        Map<String, Object> worlds = new HashMap<>();
        worlds.put("worlds", worldList);

        Map<String, Object> serverCollect = gameConfigDOS.stream().filter(config -> "server".equals(config.getConfigType()))
                .collect(toMap());

        Map<String, Object> gms = new HashMap<>();
        gms.put("world", worlds);
        gms.put("server", serverCollect);

        Map<String, Object> ymlCollect = new HashMap<>();
        ymlCollect.put("gms", gms);

        try {
            DumperOptions options = new DumperOptions();
            options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
            options.setPrettyFlow(true);
            options.setDefaultScalarStyle(DumperOptions.ScalarStyle.PLAIN);
            Yaml yaml = new Yaml(options);
            StringWriter writer = new StringWriter();
            yaml.dump(ymlCollect, writer);
            byte[] bytes = writer.toString().getBytes(StandardCharsets.UTF_8);
            Resource resource = new ByteArrayResource(bytes) {
                @Override
                public String getFilename() {
                    return "export.yml";
                }
            };
            HttpHeaders headers = new HttpHeaders();
            // 需要将CONTENT_DISPOSITION暴露给前端，否则前端识别不到头信息的CONTENT_DISPOSITION
            headers.add(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION);
            headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + resource.getFilename() + "\"");
            return new ResponseEntity<>(resource, headers, HttpStatus.OK);
        } catch (Exception e) {
            String msg = I18nUtil.getExceptionMessage("FILE_CREATE_ERROR");
            log.warn("Game configuration export rejected ({})", e.getClass().getSimpleName());
            throw new BizException(msg);
        }

    }

    public Collector<GameConfigDO, ?, Map<String, Object>> toMap() {
        return Collectors.toMap(GameConfigDO::getConfigCode, config -> {
            if ("java.util.Map".equals(config.getConfigClazz())) {
                return JSONObject.parseObject(config.getConfigValue(), new TypeReference<Map<Integer, Object>>() {
                });
            } else if ("java.lang.Float".equals(config.getConfigClazz()) || "java.lang.Double".equals(config.getConfigClazz())) {
                // 为避免科学计数，用BigDecimal
                return new BigDecimal(config.getConfigValue());
            } else {
                try {
                    // Only parse scalar types supported by the settings editor.
                    Class<?> type = switch (config.getConfigClazz()) {
                        case "java.lang.Boolean" -> Boolean.class;
                        case "java.lang.Integer" -> Integer.class;
                        case "java.lang.Long" -> Long.class;
                        case "java.lang.Short" -> Short.class;
                        case "java.lang.Byte" -> Byte.class;
                        default -> String.class;
                    };
                    if (type == String.class) return config.getConfigValue();
                    return JSONObject.parseObject(config.getConfigValue(), type);
                } catch (Exception e) {
                    return config.getConfigValue();
                }
            }
        }, (v1, v2) -> v1);
    }
}
