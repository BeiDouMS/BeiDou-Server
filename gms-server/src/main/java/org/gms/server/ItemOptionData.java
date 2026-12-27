package org.gms.server;

import org.gms.provider.Data;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.DataTool;
import org.gms.provider.wz.WZFiles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 197 TMS280 潜能 option 数据表（ItemOption.img.xml，6 位 option id + 20~25 级）。
 *
 * <p>数据来源：wz/Item.wz/ItemOption.img.xml（从 197 TMS280 移植，1.99MB / 751 个 option id /
 * 25279 个 int 节点），结构为：
 * <pre>
 *   imgdir name="000301"                    <- 6 位 option id
 *     imgdir name="info"
 *       int name="optionType" value="10"
 *       int name="reqLevel" value="100"
 *       string name="string" value="暴击率：+#incCr%"   <- 中文文案模板
 *     imgdir name="level"
 *       imgdir name="1" -> int name="incCr" value="1"
 *       ...
 * </pre>
 *
 * <p>与 s9 既有数据的关系：s9 原本没有 PotentialOption 表（迁移脚本 V1.11.7:9-10、旧
 * PotentialStatProvider 类头注释均已确认），旧 Provider 用 GRADE_PAD_R/GRADE_MAD_R 等重建值
 * 按品级段猜数值。本类用真实 197 数据替代猜测——这是「整体切到 197 的 6 位 option id，
 * 三端同步」拍板的服务端数据层部分。
 *
 * <p>边界与诚实原则：
 * <ul>
 *   <li>只读取、不修改 XML；解析失败（文件缺失 / 结构异常）优雅降级为空 Map + WARN，
 *       绝不抛异常影响服务端启动；</li>
 *   <li>属性键白名单见 {@link OptionType}：覆盖 XML 实际出现的全部属性名，未知键忽略并
 *       在首次加载时 WARN 汇总，避免魔改数据后静默丢属性；</li>
 *   <li>等级语义：本类只存每级原始属性，取几级由调用方决定——s9 Equip 无独立 optionLevel
 *       字段（itemLevel 是装备升级等级，非潜能等级），调用方 PotentialStatProvider 采用满级
 *       作为可读的保守值，详见该类注释。</li>
 * </ul>
 */
public final class ItemOptionData {
    private static final Logger log = LoggerFactory.getLogger(ItemOptionData.class);
    private static final ItemOptionData INSTANCE = new ItemOptionData();

    /** ItemOption.img 中 info 节点的文案键。 */
    private static final String INFO_STRING_KEY = "string";
    /** level 子节点容器名。 */
    private static final String LEVEL_NODE = "level";

    /** optionId -> 逐级属性表（level 从 1 开始，索引 = level - 1）。 */
    private final Map<Integer, List<OptionLevel>> options = new HashMap<>();
    /** optionId -> 中文文案模板（如「爆击率：+#incCr%」）。 */
    private final Map<Integer, String> strings = new HashMap<>();
    /** optionId -> info/optionType（10=武器/副手/徽章，11/20/51/55 等=防具/饰品）；缺失记 -1。 */
    private final Map<Integer, Integer> optionTypes = new HashMap<>();
    /** optionId -> info/reqLevel（词条需求等级；缺失记 0）。 */
    private final Map<Integer, Integer> reqLevels = new HashMap<>();
    /** 懒加载完成标记；加载失败也标记为已尝试，避免每次调用都重复解析 2MB XML。 */
    private volatile boolean loaded = false;

    private ItemOptionData() {
    }

    public static ItemOptionData getInstance() {
        return INSTANCE;
    }

    /**
     * 懒加载：首次访问任一查询 API 时解析 ItemOption.img，后续命中内存缓存。
     * 放在懒加载而非构造器，是为了不在 ItemInformationProvider 等单例初始化链上引入 2MB
     * XML 解析开销，也让解析失败可独立降级为 WARN 而不阻断任何启动流程。
     */
    private void ensureLoaded() {
        if (loaded) {
            return;
        }
        synchronized (this) {
            if (loaded) {
                return;
            }
            loaded = true; // 先置位：即使解析异常也只尝试一次，失败降级为空表
            try {
                DataProvider itemData = DataProviderFactory.getDataProvider(WZFiles.ITEM);
                Data itemOption = itemData.getData("ItemOption.img");
                if (itemOption == null) {
                    log.warn("[ItemOptionData] wz/Item.wz/ItemOption.img.xml 不存在，潜能数据降级为空表（不影响启动）");
                    return;
                }
                Map<String, Integer> unknownKeys = new LinkedHashMap<>();
                for (Data optionNode : itemOption.getChildren()) {
                    parseOption(optionNode, unknownKeys);
                }
                log.info("[ItemOptionData] 已加载 {} 个潜能 option（中文文案 {} 条）",
                        options.size(), strings.size());
                if (!unknownKeys.isEmpty()) {
                    // 新增未知属性键时给可观测告警，但不阻断——未知键本就不参与战斗属性映射。
                    log.warn("[ItemOptionData] 忽略 {} 个未知属性键（ItemOption.img 可能已更新）: {}",
                            unknownKeys.size(), unknownKeys.keySet());
                }
            } catch (Exception e) {
                // 优雅降级：任何解析异常都吞掉，只留 WARN；PotentionalStatProvider 会拿到空表并
                // 自然走「无数据回退空」的诚实边界，不影响服务端启动与战斗流程。
                options.clear();
                strings.clear();
                optionTypes.clear();
                reqLevels.clear();
                log.warn("[ItemOptionData] 解析 ItemOption.img 失败，潜能数据降级为空表（不影响启动）", e);
            }
        }
    }

    /** 解析单个 option 节点：info 取文案，level 取每级属性。 */
    private void parseOption(Data optionNode, Map<String, Integer> unknownKeys) {
        final int optionId;
        try {
            // 6 位零填充十进制字符串（如 "000301"）-> 301；同时兼容非 6 位旧 id。
            optionId = Integer.parseInt(optionNode.getName().trim());
        } catch (NumberFormatException e) {
            log.warn("[ItemOptionData] 跳过非法 option 节点名: {}", optionNode.getName());
            return;
        }

        Data infoNode = optionNode.getChildByPath("info");
        if (infoNode != null) {
            String text = DataTool.getString(infoNode.getChildByPath(INFO_STRING_KEY), null);
            if (text != null) {
                strings.put(optionId, text);
            }
            optionTypes.put(optionId, DataTool.getInt(OptionType.optionType.getXmlName(), infoNode, -1));
            reqLevels.put(optionId, DataTool.getInt(OptionType.reqLevel.getXmlName(), infoNode, 0));
        }

        Data levelNode = optionNode.getChildByPath(LEVEL_NODE);
        if (levelNode == null) {
            return;
        }
        List<OptionLevel> levels = new ArrayList<>();
        for (Data oneLevel : levelNode.getChildren()) {
            final int level;
            try {
                level = Integer.parseInt(oneLevel.getName().trim());
            } catch (NumberFormatException e) {
                continue; // 非数字层级节点直接跳过
            }
            if (level <= 0) {
                continue;
            }
            EnumMap<OptionType, Integer> stats = new EnumMap<>(OptionType.class);
            for (Data statNode : oneLevel.getChildren()) {
                // 只接受数值节点：int（本数据全集实测只有 int 与 string 两类）。
                // string 出现在 info 下，level 下若有 string 则属异常/扩展，跳过即可。
                Object value = statNode.getData();
                if (!(value instanceof Number)) {
                    continue;
                }
                OptionType type = OptionType.fromXmlName(statNode.getName());
                if (type == null) {
                    unknownKeys.merge(statNode.getName(), 1, Integer::sum);
                    continue;
                }
                stats.put(type, ((Number) value).intValue());
            }
            // XML 的 level 一般从 1 连续到 20~25；为防洞，按 level 补空级。
            while (levels.size() < level) {
                levels.add(OptionLevel.EMPTY);
            }
            levels.set(level - 1, new OptionLevel(level, stats));
        }
        if (!levels.isEmpty()) {
            options.put(optionId, Collections.unmodifiableList(levels));
        }
    }

    /**
     * 取 option 全部等级数据；无此 id 返回 null（调用方需自行判空）。
     */
    public List<OptionLevel> getOption(int optionId) {
        ensureLoaded();
        return options.get(optionId);
    }

    /**
     * 取 option 指定等级、指定属性的值；任一环节缺失返回 0。
     * level 从 1 开始；传 <=0 或超上限均返回 0，不做 clamp（诚实边界：超出范围即无数据）。
     */
    public int getStatValue(int optionId, int level, OptionType key) {
        if (key == null || level <= 0) {
            return 0;
        }
        List<OptionLevel> levels = getOption(optionId);
        if (levels == null || level > levels.size()) {
            return 0;
        }
        Integer value = levels.get(level - 1).stats.get(key);
        return value == null ? 0 : value;
    }

    /** 取中文文案模板（可能为 null），如「爆击率：+#incCr%」。 */
    public String getString(int optionId) {
        ensureLoaded();
        return strings.get(optionId);
    }

    /** 全部已加载 option id（不可修改视图）。 */
    public List<Integer> getAllIds() {
        ensureLoaded();
        return Collections.unmodifiableList(new ArrayList<>(options.keySet()));
    }

    /** 取 option 的 info/optionType（部位类别；缺失返回 -1）。 */
    public int getOptionType(int optionId) {
        ensureLoaded();
        return optionTypes.getOrDefault(optionId, -1);
    }

    /** 取 option 的 info/reqLevel（词条需求等级；缺失返回 0）。 */
    public int getReqLevel(int optionId) {
        ensureLoaded();
        return reqLevels.getOrDefault(optionId, 0);
    }

    /**
     * 一级潜能属性的原始数值表。level 为该级序号（1 起），stats 为该级全部属性的枚举映射。
     * 不可变对象：加载完成后只读共享，fight 热路径可直接读无需同步。
     */
    public static final class OptionLevel {
        /** 全空级占位，用于填补 XML 中可能出现的等级洞。 */
        private static final OptionLevel EMPTY = new OptionLevel(0, new EnumMap<>(OptionType.class));

        private final int level;
        private final EnumMap<OptionType, Integer> stats;

        private OptionLevel(int level, EnumMap<OptionType, Integer> stats) {
            this.level = level;
            this.stats = stats;
        }

        public int getLevel() {
            return level;
        }

        /** 只读属性视图；无该属性返回 null（调用方应按缺失处理，勿当 0 语义混淆）。 */
        public Integer get(OptionType key) {
            return stats.get(key);
        }

        /** 是否含指定属性（0 值也算存在，与「缺失」区分）。 */
        public boolean has(OptionType key) {
            return stats.containsKey(key);
        }
    }

    /**
     * 潜能属性键枚举，覆盖 ItemOption.img.xml 实测出现的全部属性名。
     *
     * <p>属性键来自 197 TMS280 的 StructItemOption（int 型），名字与 XML 属性名严格一致；
     * 未在枚举内的键会在加载时 WARN 汇总并忽略。战斗侧能否映射到 CombatStatType 是另一回事
     * ——例如 incSTR/incPAD 等基础属性、incEXPr 等本版 CombatStatType 无对应键，
     * 由 PotentialStatProvider 显式列出未映射清单，不臆造映射。
     */
    public enum OptionType {
        // ---- 基础属性（加算/百分比/等级加值三类）----
        incSTR("incSTR"), incDEX("incDEX"), incINT("incINT"), incLUK("incLUK"),
        incSTRr("incSTRr"), incDEXr("incDEXr"), incINTr("incINTr"), incLUKr("incLUKr"),
        incSTRlv("incSTRlv"), incDEXlv("incDEXlv"), incINTlv("incINTlv"), incLUKlv("incLUKlv"),
        incMHP("incMHP"), incMMP("incMMP"),
        incMHPr("incMHPr"), incMMPr("incMMPr"),
        incMHPlv("incMHPlv"),
        // ---- 攻击 / 防御 ----
        incPAD("incPAD"), incMAD("incMAD"), incPDD("incPDD"),
        incPADr("incPADr"), incMADr("incMADr"), incPDDr("incPDDr"),
        incPADlv("incPADlv"), incMADlv("incMADlv"),
        // ---- 暴击 / 伤害 ----
        incCr("incCr"),
        incCriticaldamage("incCriticaldamage"),
        incCriticaldamageMin("incCriticaldamageMin"), incCriticaldamageMax("incCriticaldamageMax"),
        incDAMr("incDAMr"),
        boss("boss"),
        ignoreTargetDEF("ignoreTargetDEF"),
        ignoreDAM("ignoreDAM"), ignoreDAMr("ignoreDAMr"),
        DAMreflect("DAMreflect"),
        // ---- 技能 / 其他 ----
        incAllskill("incAllskill"),
        incAsrR("incAsrR"),
        incSpeed("incSpeed"), incJump("incJump"),
        incEXPr("incEXPr"), incMesoProp("incMesoProp"), incRewardProp("incRewardProp"),
        incTerR("incTerR"),
        mpconReduce("mpconReduce"), reduceCooltime("reduceCooltime"),
        RecoveryHP("RecoveryHP"), RecoveryMP("RecoveryMP"), RecoveryUP("RecoveryUP"),
        HP("HP"), MP("MP"),
        attackType("attackType"), face("face"),
        // ---- info 节点辅助键（非战斗属性，白名单收录以免刷 WARN；调用方不应映射到战斗属性）----
        optionType("optionType"), reqLevel("reqLevel"), prop("prop"), time("time"),
        /** 部分异常状态类 option（如 010221 中毒）用 level 存效果等级，与外层等级目录同名。 */
        level("level");

        private final String xmlName;

        OptionType(String xmlName) {
            this.xmlName = xmlName;
        }

        public String getXmlName() {
            return xmlName;
        }

        /** XML 属性名 -> 枚举；未知返回 null。注意大小写敏感，与 XML 原样一致。 */
        public static OptionType fromXmlName(String xmlName) {
            if (xmlName == null) {
                return null;
            }
            for (OptionType t : values()) {
                if (t.xmlName.equals(xmlName)) {
                    return t;
                }
            }
            return null;
        }
    }
}
