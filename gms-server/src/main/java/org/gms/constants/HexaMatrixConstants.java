/*
 * HEXA 矩阵常量（TMS 282.3 → s9 移植）。
 *
 * 来源（均已实读，行号级）：
 *   - evidence/tms282/hexa-connect-skills.tsv(576 行)：TMS 282.3 客户端
 *     Etc/HexaCore.img 的 coreData/<core>/connectSkill 全量 dump（2026-09-29）；
 *     core_id → connect_skills（逗号分隔多个 6 转技能 ID）。
 *     hexa-connect-skills.tsv:2 注明 HexaCore.load() 用本表替换 265 connectSkill 列表；
 *     同名 coreId 后出现者为完整版，static block 后写覆盖前写，得到最终完整列表。
 *   - evidence/tms282/HexaMatrixConstants.java:24-34 getHexaStatByCoreID：
 *     属性核心 ID 50000000/50000001/50000002。
 *   - 快速转职.js:386-403 grantSixthJobSkills：6 转技能 changeSkillLevel 满级 30。
 *
 * 用途：C→S 0x0490 type0 激活携带 coreId（100000xx 等），服务端经本表映射到
 *      connectSkill（1141500 等 6 转技能 ID）写入 HexaSkill.skillId；技能等级赋予
 *      已由快速转职.js 完成，本类不重复赋予等级（职责边界）。
 */
package org.gms.constants;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class HexaMatrixConstants {
    /** 6 转技能满级（快速转职.js:386-403 grantSixthJobSkills changeSkillLevel=30）。 */
    public static final int MAX_HEXA_LEVEL = 30;
    /** HEXA 属性核心 ID（TMS282 HexaMatrixConstants.java:24-34 getHexaStatByCoreID）。 */
    public static final int STAT_CORE_ID_0 = 50000000;
    public static final int STAT_CORE_ID_1 = 50000001;
    public static final int STAT_CORE_ID_2 = 50000002;
    /** coreId → 6 转技能 ID 列表（含 skill/mastery/boost/common 全部 core 类型）。 */
    private static final Map<Integer, int[]> CONNECT_SKILLS = new HashMap<>();
    /** [VSkill-6th] 6转技能全量 ID 集合（来自 CONNECT_SKILLS 全部 value，启动期一次性构建）。 */
    private static final Set<Integer> SIXTH_JOB_SKILL_IDS = new HashSet<>();
    private static final Map<Integer, Integer> ACTIVE_CORES = new HashMap<>();
    /** [VSkill-6th] 上线级日志：仅记录装载/命中异常，不打高频判定路径。 */
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(HexaMatrixConstants.class);

    static {
        CONNECT_SKILLS.put(10000000, new int[]{1141500});
        CONNECT_SKILLS.put(10000001, new int[]{1241500});
        CONNECT_SKILLS.put(10000002, new int[]{1341500});
        CONNECT_SKILLS.put(10000003, new int[]{2141500});
        CONNECT_SKILLS.put(10000004, new int[]{2241500});
        CONNECT_SKILLS.put(10000005, new int[]{2341500});
        CONNECT_SKILLS.put(10000006, new int[]{3141500});
        CONNECT_SKILLS.put(10000007, new int[]{3241500});
        CONNECT_SKILLS.put(10000008, new int[]{3341500});
        CONNECT_SKILLS.put(10000009, new int[]{4141500});
        CONNECT_SKILLS.put(10000010, new int[]{4241500});
        CONNECT_SKILLS.put(10000011, new int[]{4361500});
        CONNECT_SKILLS.put(10000012, new int[]{5141500});
        CONNECT_SKILLS.put(10000013, new int[]{5241500});
        CONNECT_SKILLS.put(10000014, new int[]{5341500});
        CONNECT_SKILLS.put(10000015, new int[]{51141500});
        CONNECT_SKILLS.put(10000016, new int[]{11141500});
        CONNECT_SKILLS.put(10000017, new int[]{12141500});
        CONNECT_SKILLS.put(10000018, new int[]{13141500});
        CONNECT_SKILLS.put(10000019, new int[]{14141500});
        CONNECT_SKILLS.put(10000020, new int[]{15141500});
        CONNECT_SKILLS.put(10000021, new int[]{21141500});
        CONNECT_SKILLS.put(10000022, new int[]{22201500});
        CONNECT_SKILLS.put(10000023, new int[]{27141500});
        CONNECT_SKILLS.put(10000024, new int[]{23141500});
        CONNECT_SKILLS.put(10000025, new int[]{24141500});
        CONNECT_SKILLS.put(10000026, new int[]{25141500});
        CONNECT_SKILLS.put(10000027, new int[]{37141500});
        CONNECT_SKILLS.put(10000028, new int[]{32141500});
        CONNECT_SKILLS.put(10000029, new int[]{33141500});
        CONNECT_SKILLS.put(10000030, new int[]{36141500});
        CONNECT_SKILLS.put(10000031, new int[]{35141500});
        CONNECT_SKILLS.put(10000032, new int[]{31141500});
        CONNECT_SKILLS.put(10000033, new int[]{31241500});
        CONNECT_SKILLS.put(10000034, new int[]{61141500});
        CONNECT_SKILLS.put(10000035, new int[]{63141500});
        CONNECT_SKILLS.put(10000036, new int[]{64141500});
        CONNECT_SKILLS.put(10000037, new int[]{65141500});
        CONNECT_SKILLS.put(10000038, new int[]{101141500});
        CONNECT_SKILLS.put(10000039, new int[]{142141500});
        CONNECT_SKILLS.put(10000040, new int[]{151141500});
        CONNECT_SKILLS.put(10000041, new int[]{152141500});
        CONNECT_SKILLS.put(10000042, new int[]{154141500});
        CONNECT_SKILLS.put(10000043, new int[]{155141500});
        CONNECT_SKILLS.put(10000044, new int[]{162141500});
        CONNECT_SKILLS.put(10000045, new int[]{164141500});
        CONNECT_SKILLS.put(10000046, new int[]{41141500});
        CONNECT_SKILLS.put(10000047, new int[]{42141500});
        CONNECT_SKILLS.put(10000048, new int[]{172141500});
        CONNECT_SKILLS.put(10000049, new int[]{175141500});
        CONNECT_SKILLS.put(10000050, new int[]{161141500});
        CONNECT_SKILLS.put(10000052, new int[]{1141502});
        CONNECT_SKILLS.put(10000053, new int[]{1241504});
        CONNECT_SKILLS.put(10000054, new int[]{1341502});
        CONNECT_SKILLS.put(10000055, new int[]{2141504});
        CONNECT_SKILLS.put(10000056, new int[]{2241505});
        CONNECT_SKILLS.put(10000057, new int[]{2341507});
        CONNECT_SKILLS.put(10000058, new int[]{3141503});
        CONNECT_SKILLS.put(10000059, new int[]{3241502});
        CONNECT_SKILLS.put(10000060, new int[]{3341505});
        CONNECT_SKILLS.put(10000061, new int[]{4141503});
        CONNECT_SKILLS.put(10000062, new int[]{4241503});
        CONNECT_SKILLS.put(10000063, new int[]{4361504});
        CONNECT_SKILLS.put(10000064, new int[]{5141507});
        CONNECT_SKILLS.put(10000065, new int[]{5241503});
        CONNECT_SKILLS.put(10000066, new int[]{5341502});
        CONNECT_SKILLS.put(10000067, new int[]{51141503});
        CONNECT_SKILLS.put(10000068, new int[]{11141503});
        CONNECT_SKILLS.put(10000069, new int[]{12141503});
        CONNECT_SKILLS.put(10000070, new int[]{13141506});
        CONNECT_SKILLS.put(10000071, new int[]{14141503});
        CONNECT_SKILLS.put(10000072, new int[]{15141502});
        CONNECT_SKILLS.put(10000073, new int[]{21141503});
        CONNECT_SKILLS.put(10000074, new int[]{22201502});
        CONNECT_SKILLS.put(10000075, new int[]{27141502});
        CONNECT_SKILLS.put(10000076, new int[]{23141505});
        CONNECT_SKILLS.put(10000077, new int[]{24141503});
        CONNECT_SKILLS.put(10000078, new int[]{25141503});
        CONNECT_SKILLS.put(10000079, new int[]{37141502});
        CONNECT_SKILLS.put(10000080, new int[]{32141502});
        CONNECT_SKILLS.put(10000081, new int[]{33141504});
        CONNECT_SKILLS.put(10000082, new int[]{36141504});
        CONNECT_SKILLS.put(10000083, new int[]{35141504});
        CONNECT_SKILLS.put(10000084, new int[]{31141504});
        CONNECT_SKILLS.put(10000085, new int[]{31241503});
        CONNECT_SKILLS.put(10000086, new int[]{61141502});
        CONNECT_SKILLS.put(10000087, new int[]{63141506});
        CONNECT_SKILLS.put(10000088, new int[]{64141503});
        CONNECT_SKILLS.put(10000089, new int[]{65141504});
        CONNECT_SKILLS.put(10000090, new int[]{101141503});
        CONNECT_SKILLS.put(10000091, new int[]{142141502});
        CONNECT_SKILLS.put(10000092, new int[]{151141502});
        CONNECT_SKILLS.put(10000093, new int[]{152141508});
        CONNECT_SKILLS.put(10000094, new int[]{154141504});
        CONNECT_SKILLS.put(10000095, new int[]{155141502});
        CONNECT_SKILLS.put(10000096, new int[]{161141506});
        CONNECT_SKILLS.put(10000097, new int[]{162141502});
        CONNECT_SKILLS.put(10000098, new int[]{164141503});
        CONNECT_SKILLS.put(10000099, new int[]{42141501});
        CONNECT_SKILLS.put(10000100, new int[]{41141505});
        CONNECT_SKILLS.put(10000101, new int[]{175141503});
        CONNECT_SKILLS.put(10000102, new int[]{172141501});
        CONNECT_SKILLS.put(20000000, new int[]{1141000});
        CONNECT_SKILLS.put(20000001, new int[]{1241000,1240001});
        CONNECT_SKILLS.put(20000002, new int[]{1341000});
        CONNECT_SKILLS.put(20000003, new int[]{2141000});
        CONNECT_SKILLS.put(20000004, new int[]{2241000});
        CONNECT_SKILLS.put(20000005, new int[]{2341000});
        CONNECT_SKILLS.put(20000006, new int[]{3141000});
        CONNECT_SKILLS.put(20000007, new int[]{3241000});
        CONNECT_SKILLS.put(20000008, new int[]{3341000,3341002});
        CONNECT_SKILLS.put(20000009, new int[]{4141000});
        CONNECT_SKILLS.put(20000010, new int[]{4241000});
        CONNECT_SKILLS.put(20000011, new int[]{4361000});
        CONNECT_SKILLS.put(20000012, new int[]{5141000});
        CONNECT_SKILLS.put(20000013, new int[]{5241000});
        CONNECT_SKILLS.put(20000014, new int[]{5341000});
        CONNECT_SKILLS.put(20000015, new int[]{51141000});
        CONNECT_SKILLS.put(20000016, new int[]{11141200});
        CONNECT_SKILLS.put(20000017, new int[]{12141000});
        CONNECT_SKILLS.put(20000018, new int[]{13141000});
        CONNECT_SKILLS.put(20000019, new int[]{14141000});
        CONNECT_SKILLS.put(20000020, new int[]{15141000});
        CONNECT_SKILLS.put(20000021, new int[]{21141000});
        CONNECT_SKILLS.put(20000022, new int[]{22201000});
        CONNECT_SKILLS.put(20000023, new int[]{27141000});
        CONNECT_SKILLS.put(20000024, new int[]{23141000});
        CONNECT_SKILLS.put(20000025, new int[]{24141000});
        CONNECT_SKILLS.put(20000026, new int[]{25141000});
        CONNECT_SKILLS.put(20000027, new int[]{37141000,37141001});
        CONNECT_SKILLS.put(20000028, new int[]{32141000});
        CONNECT_SKILLS.put(20000029, new int[]{33141000});
        CONNECT_SKILLS.put(20000030, new int[]{36141000});
        CONNECT_SKILLS.put(20000031, new int[]{35141000});
        CONNECT_SKILLS.put(20000032, new int[]{31141000});
        CONNECT_SKILLS.put(20000033, new int[]{31241000});
        CONNECT_SKILLS.put(20000034, new int[]{61141000});
        CONNECT_SKILLS.put(20000035, new int[]{63141000,63141004});
        CONNECT_SKILLS.put(20000036, new int[]{64141000});
        CONNECT_SKILLS.put(20000037, new int[]{65141000});
        CONNECT_SKILLS.put(20000038, new int[]{101141000,101141006,101141012});
        CONNECT_SKILLS.put(20000039, new int[]{142140001,142141002});
        CONNECT_SKILLS.put(20000040, new int[]{151141000,151141002,151140003});
        CONNECT_SKILLS.put(20000041, new int[]{152141000});
        CONNECT_SKILLS.put(20000042, new int[]{154141000,154141001});
        CONNECT_SKILLS.put(20000043, new int[]{155141000,155141004,155141011,155141016});
        CONNECT_SKILLS.put(20000044, new int[]{162141000});
        CONNECT_SKILLS.put(20000045, new int[]{164141000,164141005,164141011,164141029});
        CONNECT_SKILLS.put(20000046, new int[]{41141000,41141001});
        CONNECT_SKILLS.put(20000047, new int[]{42141000,42141001});
        CONNECT_SKILLS.put(20000048, new int[]{172141000});
        CONNECT_SKILLS.put(20000049, new int[]{175141000,175141003});
        CONNECT_SKILLS.put(20000050, new int[]{1141002});
        CONNECT_SKILLS.put(20000051, new int[]{1241003,1241005});
        CONNECT_SKILLS.put(20000052, new int[]{1341001,1341003});
        CONNECT_SKILLS.put(20000053, new int[]{2141003,2141005});
        CONNECT_SKILLS.put(20000054, new int[]{2241002,2241003});
        CONNECT_SKILLS.put(20000055, new int[]{2341002,2341004});
        CONNECT_SKILLS.put(20000056, new int[]{3141004,3141002});
        CONNECT_SKILLS.put(20000057, new int[]{3241005});
        CONNECT_SKILLS.put(20000058, new int[]{3341004,3341005});
        CONNECT_SKILLS.put(20000059, new int[]{4141003});
        CONNECT_SKILLS.put(20000060, new int[]{4241006});
        CONNECT_SKILLS.put(20000061, new int[]{4361001});
        CONNECT_SKILLS.put(20000062, new int[]{5140004,5141009});
        CONNECT_SKILLS.put(20000063, new int[]{5241002,5241009});
        CONNECT_SKILLS.put(20000064, new int[]{5341002,5341001,5341005,5341006});
        CONNECT_SKILLS.put(20000065, new int[]{51141002});
        CONNECT_SKILLS.put(20000066, new int[]{11141002,11141003});
        CONNECT_SKILLS.put(20000067, new int[]{12141007});
        CONNECT_SKILLS.put(20000068, new int[]{13141001});
        CONNECT_SKILLS.put(20000069, new int[]{14141004,14141012});
        CONNECT_SKILLS.put(20000070, new int[]{15141003});
        CONNECT_SKILLS.put(20000071, new int[]{21141004});
        CONNECT_SKILLS.put(20000072, new int[]{22201003,22201002,22201004,22201005});
        CONNECT_SKILLS.put(20000073, new int[]{27141001,27140002});
        CONNECT_SKILLS.put(20000074, new int[]{23141007,23141005,23141003});
        CONNECT_SKILLS.put(20000075, new int[]{24141001,24141003});
        CONNECT_SKILLS.put(20000076, new int[]{25141001});
        CONNECT_SKILLS.put(20000077, new int[]{37141002,37141007});
        CONNECT_SKILLS.put(20000078, new int[]{32141001,32141002});
        CONNECT_SKILLS.put(20000079, new int[]{33140003,33140004,33140005});
        CONNECT_SKILLS.put(20000080, new int[]{36141007,36141005});
        CONNECT_SKILLS.put(20000081, new int[]{35141003});
        CONNECT_SKILLS.put(20000082, new int[]{31141002,31141008});
        CONNECT_SKILLS.put(20000083, new int[]{31241002});
        CONNECT_SKILLS.put(20000084, new int[]{61141002,61141006});
        CONNECT_SKILLS.put(20000085, new int[]{63141007,63141009,63141010,63141011});
        CONNECT_SKILLS.put(20000086, new int[]{64141004});
        CONNECT_SKILLS.put(20000087, new int[]{65141001,65141004});
        CONNECT_SKILLS.put(20000088, new int[]{101141017,101141014});
        CONNECT_SKILLS.put(20000089, new int[]{142141000});
        CONNECT_SKILLS.put(20000090, new int[]{151141004,151141005});
        CONNECT_SKILLS.put(20000091, new int[]{152141007,152141008,152141009});
        CONNECT_SKILLS.put(20000092, new int[]{154141003,154141007,154141009});
        CONNECT_SKILLS.put(20000093, new int[]{155141021,155141024,155141027});
        CONNECT_SKILLS.put(20000094, new int[]{162141001,162141002,162141005,162141007});
        CONNECT_SKILLS.put(20000095, new int[]{164141035,164141031,164141030});
        CONNECT_SKILLS.put(20000096, new int[]{41141004,41141005});
        CONNECT_SKILLS.put(20000097, new int[]{42141003,42141007,42141010});
        CONNECT_SKILLS.put(20000098, new int[]{172141001,172141003});
        CONNECT_SKILLS.put(20000099, new int[]{175141006,175141010,175141011});
        CONNECT_SKILLS.put(20000100, new int[]{1141003,1140005});
        CONNECT_SKILLS.put(20000101, new int[]{1241007});
        CONNECT_SKILLS.put(20000102, new int[]{1340007,1340004});
        CONNECT_SKILLS.put(20000103, new int[]{2141007,2141009,2141006});
        CONNECT_SKILLS.put(20000104, new int[]{2241005,2240006});
        CONNECT_SKILLS.put(20000105, new int[]{2341007,2341006,2341013});
        CONNECT_SKILLS.put(20000106, new int[]{3141005,3141012,3141009});
        CONNECT_SKILLS.put(20000107, new int[]{3241012,3241013});
        CONNECT_SKILLS.put(20000108, new int[]{3341008,3341006,3341010});
        CONNECT_SKILLS.put(20000109, new int[]{4141005,4141007,4140011});
        CONNECT_SKILLS.put(20000110, new int[]{4241012,4241011});
        CONNECT_SKILLS.put(20000111, new int[]{4361002,4360006});
        CONNECT_SKILLS.put(20000112, new int[]{5141011});
        CONNECT_SKILLS.put(20000113, new int[]{5241005,5241007});
        CONNECT_SKILLS.put(20000114, new int[]{5341014});
        CONNECT_SKILLS.put(20000115, new int[]{51141015,51141013});
        CONNECT_SKILLS.put(20000116, new int[]{11141004});
        CONNECT_SKILLS.put(20000117, new int[]{12140015,12141010});
        CONNECT_SKILLS.put(20000118, new int[]{13141004,13141003,13141005});
        CONNECT_SKILLS.put(20000119, new int[]{14141017});
        CONNECT_SKILLS.put(20000120, new int[]{15141006,15141007});
        CONNECT_SKILLS.put(20000121, new int[]{21141009});
        CONNECT_SKILLS.put(20000122, new int[]{22201007,22200009,22201006,22200008});
        CONNECT_SKILLS.put(20000123, new int[]{27141004,27140005});
        CONNECT_SKILLS.put(20000124, new int[]{23141011,23141012,23141010});
        CONNECT_SKILLS.put(20000125, new int[]{24140004});
        CONNECT_SKILLS.put(20000126, new int[]{25141003,25141006,25141008});
        CONNECT_SKILLS.put(20000127, new int[]{37141008,37141009,37141011});
        CONNECT_SKILLS.put(20000128, new int[]{32141005});
        CONNECT_SKILLS.put(20000129, new int[]{33141007,33141008});
        CONNECT_SKILLS.put(20000130, new int[]{36141009,36141012});
        CONNECT_SKILLS.put(20000131, new int[]{35141004});
        CONNECT_SKILLS.put(20000132, new int[]{31141012,31141009});
        CONNECT_SKILLS.put(20000133, new int[]{31241007,31240014});
        CONNECT_SKILLS.put(20000134, new int[]{61141009});
        CONNECT_SKILLS.put(20000135, new int[]{63141013,63141018,63141024,63141022});
        CONNECT_SKILLS.put(20000136, new int[]{64141030,64141034,64141032,64141008,64141021});
        CONNECT_SKILLS.put(20000137, new int[]{65141005});
        CONNECT_SKILLS.put(20000138, new int[]{101141023,101141021});
        CONNECT_SKILLS.put(20000139, new int[]{142141003,142141007});
        CONNECT_SKILLS.put(20000140, new int[]{151141010,151141011,151141014,151141016});
        CONNECT_SKILLS.put(20000141, new int[]{152141010,152141011,152141012});
        CONNECT_SKILLS.put(20000142, new int[]{154141011,154141010,154141012});
        CONNECT_SKILLS.put(20000143, new int[]{155141034,155141031,155141029});
        CONNECT_SKILLS.put(20000144, new int[]{162141010,162141012,162141015,162141018});
        CONNECT_SKILLS.put(20000145, new int[]{164141054,164141056});
        CONNECT_SKILLS.put(20000146, new int[]{1141008,1140009,1141006});
        CONNECT_SKILLS.put(20000147, new int[]{1240008,1241009});
        CONNECT_SKILLS.put(20000148, new int[]{1341008});
        CONNECT_SKILLS.put(20000149, new int[]{2141014,2141012,2141010});
        CONNECT_SKILLS.put(20000150, new int[]{2241007,2241009});
        CONNECT_SKILLS.put(20000151, new int[]{2341009,2341011});
        CONNECT_SKILLS.put(20000152, new int[]{3141013,3141015});
        CONNECT_SKILLS.put(20000153, new int[]{3240014,3241015});
        CONNECT_SKILLS.put(20000154, new int[]{3341024,3341016,3340025});
        CONNECT_SKILLS.put(20000155, new int[]{4141008,4141009});
        CONNECT_SKILLS.put(20000156, new int[]{4241015,4241013,4240016});
        CONNECT_SKILLS.put(20000157, new int[]{4361003,4361005});
        CONNECT_SKILLS.put(20000158, new int[]{5141015});
        CONNECT_SKILLS.put(20000159, new int[]{5241015,5241010,5241018,5241017});
        CONNECT_SKILLS.put(20000160, new int[]{5341012,5341009});
        CONNECT_SKILLS.put(20000161, new int[]{51141016,51140018,51141019});
        CONNECT_SKILLS.put(20000162, new int[]{11141005,11141006});
        CONNECT_SKILLS.put(20000163, new int[]{12141017});
        CONNECT_SKILLS.put(20000164, new int[]{13141006,13141007});
        CONNECT_SKILLS.put(20000165, new int[]{14141018,14141019});
        CONNECT_SKILLS.put(20000166, new int[]{15140008,15140010});
        CONNECT_SKILLS.put(20000167, new int[]{21141013,21141014,21140012});
        CONNECT_SKILLS.put(20000168, new int[]{22201010,22200016,22201015,22201011,22200012,22200014});
        CONNECT_SKILLS.put(20000169, new int[]{27141007});
        CONNECT_SKILLS.put(20000170, new int[]{23141013,23140017});
        CONNECT_SKILLS.put(20000171, new int[]{24141006,24141008});
        CONNECT_SKILLS.put(20000172, new int[]{25141007});
        CONNECT_SKILLS.put(20000173, new int[]{37141012,37141015});
        CONNECT_SKILLS.put(20000174, new int[]{32141008});
        CONNECT_SKILLS.put(20000175, new int[]{33140011,33140006,33141009});
        CONNECT_SKILLS.put(20000176, new int[]{36141014});
        CONNECT_SKILLS.put(20000177, new int[]{35141006,35141007,35141008,35141011});
        CONNECT_SKILLS.put(20000178, new int[]{31141013,31140016});
        CONNECT_SKILLS.put(20000179, new int[]{31241012,31240013});
        CONNECT_SKILLS.put(20000180, new int[]{61141015,61141013});
        CONNECT_SKILLS.put(20000181, new int[]{63141015,63141025,63141026});
        CONNECT_SKILLS.put(20000182, new int[]{64141022,64141027,64141028,64141023,64141013,64141011});
        CONNECT_SKILLS.put(20000183, new int[]{65141006,65140007});
        CONNECT_SKILLS.put(20000184, new int[]{101141029,101141026,101141033,101140034});
        CONNECT_SKILLS.put(20000185, new int[]{142140008});
        CONNECT_SKILLS.put(20000186, new int[]{151140006,151141015,151141017});
        CONNECT_SKILLS.put(20000187, new int[]{152141014,152140016,152141015});
        CONNECT_SKILLS.put(20000188, new int[]{154141013,154141014});
        CONNECT_SKILLS.put(20000189, new int[]{155141035});
        CONNECT_SKILLS.put(20000190, new int[]{162141020});
        CONNECT_SKILLS.put(20000191, new int[]{164141059,164141057});
        CONNECT_SKILLS.put(20000192, new int[]{41141006});
        CONNECT_SKILLS.put(20000193, new int[]{42141013,42141015});
        CONNECT_SKILLS.put(20000194, new int[]{172141004});
        CONNECT_SKILLS.put(20000195, new int[]{175141012,175141015,175141014});
        CONNECT_SKILLS.put(20000196, new int[]{41141008});
        CONNECT_SKILLS.put(20000197, new int[]{42141019,42141023});
        CONNECT_SKILLS.put(20000198, new int[]{172141005,172141007,172141010});
        CONNECT_SKILLS.put(20000199, new int[]{175141016});
        CONNECT_SKILLS.put(20000200, new int[]{161141000});
        CONNECT_SKILLS.put(20000201, new int[]{161141001,161140010});
        CONNECT_SKILLS.put(20000202, new int[]{161140005,161141002,161141003,161141004});
        CONNECT_SKILLS.put(20000203, new int[]{161140007,161141009});
        CONNECT_SKILLS.put(30000000, new int[]{500004000});
        CONNECT_SKILLS.put(30000001, new int[]{500004001});
        CONNECT_SKILLS.put(30000002, new int[]{500004002});
        CONNECT_SKILLS.put(30000003, new int[]{500004003});
        CONNECT_SKILLS.put(30000004, new int[]{500004004});
        CONNECT_SKILLS.put(30000005, new int[]{500004005});
        CONNECT_SKILLS.put(30000006, new int[]{500004006});
        CONNECT_SKILLS.put(30000007, new int[]{500004007});
        CONNECT_SKILLS.put(30000008, new int[]{500004008});
        CONNECT_SKILLS.put(30000009, new int[]{500004009});
        CONNECT_SKILLS.put(30000010, new int[]{500004010});
        CONNECT_SKILLS.put(30000011, new int[]{500004011});
        CONNECT_SKILLS.put(30000012, new int[]{500004012});
        CONNECT_SKILLS.put(30000013, new int[]{500004013});
        CONNECT_SKILLS.put(30000014, new int[]{500004014});
        CONNECT_SKILLS.put(30000015, new int[]{500004015});
        CONNECT_SKILLS.put(30000016, new int[]{500004016});
        CONNECT_SKILLS.put(30000017, new int[]{500004017});
        CONNECT_SKILLS.put(30000018, new int[]{500004018});
        CONNECT_SKILLS.put(30000019, new int[]{500004019});
        CONNECT_SKILLS.put(30000020, new int[]{500004020});
        CONNECT_SKILLS.put(30000021, new int[]{500004021});
        CONNECT_SKILLS.put(30000022, new int[]{500004022});
        CONNECT_SKILLS.put(30000023, new int[]{500004023});
        CONNECT_SKILLS.put(30000024, new int[]{500004024});
        CONNECT_SKILLS.put(30000025, new int[]{500004025});
        CONNECT_SKILLS.put(30000026, new int[]{500004026});
        CONNECT_SKILLS.put(30000027, new int[]{500004027});
        CONNECT_SKILLS.put(30000028, new int[]{500004028});
        CONNECT_SKILLS.put(30000029, new int[]{500004029});
        CONNECT_SKILLS.put(30000030, new int[]{500004030});
        CONNECT_SKILLS.put(30000031, new int[]{500004031});
        CONNECT_SKILLS.put(30000032, new int[]{500004032});
        CONNECT_SKILLS.put(30000033, new int[]{500004033});
        CONNECT_SKILLS.put(30000034, new int[]{500004034});
        CONNECT_SKILLS.put(30000035, new int[]{500004035});
        CONNECT_SKILLS.put(30000036, new int[]{500004036});
        CONNECT_SKILLS.put(30000037, new int[]{500004037});
        CONNECT_SKILLS.put(30000038, new int[]{500004038});
        CONNECT_SKILLS.put(30000039, new int[]{500004039});
        CONNECT_SKILLS.put(30000040, new int[]{500004040});
        CONNECT_SKILLS.put(30000041, new int[]{500004041});
        CONNECT_SKILLS.put(30000042, new int[]{500004042});
        CONNECT_SKILLS.put(30000043, new int[]{500004043});
        CONNECT_SKILLS.put(30000044, new int[]{500004044});
        CONNECT_SKILLS.put(30000045, new int[]{500004045});
        CONNECT_SKILLS.put(30000046, new int[]{500004046});
        CONNECT_SKILLS.put(30000047, new int[]{500004047});
        CONNECT_SKILLS.put(30000048, new int[]{500004048});
        CONNECT_SKILLS.put(30000049, new int[]{500004049});
        CONNECT_SKILLS.put(30000050, new int[]{500004050});
        CONNECT_SKILLS.put(30000051, new int[]{500004051});
        CONNECT_SKILLS.put(30000052, new int[]{500004052});
        CONNECT_SKILLS.put(30000053, new int[]{500004053});
        CONNECT_SKILLS.put(30000054, new int[]{500004054});
        CONNECT_SKILLS.put(30000055, new int[]{500004055});
        CONNECT_SKILLS.put(30000056, new int[]{500004056});
        CONNECT_SKILLS.put(30000057, new int[]{500004057});
        CONNECT_SKILLS.put(30000058, new int[]{500004058});
        CONNECT_SKILLS.put(30000059, new int[]{500004059});
        CONNECT_SKILLS.put(30000060, new int[]{500004060});
        CONNECT_SKILLS.put(30000061, new int[]{500004061});
        CONNECT_SKILLS.put(30000062, new int[]{500004062});
        CONNECT_SKILLS.put(30000063, new int[]{500004063});
        CONNECT_SKILLS.put(30000064, new int[]{500004064});
        CONNECT_SKILLS.put(30000065, new int[]{500004065});
        CONNECT_SKILLS.put(30000066, new int[]{500004066});
        CONNECT_SKILLS.put(30000067, new int[]{500004067});
        CONNECT_SKILLS.put(30000068, new int[]{500004068});
        CONNECT_SKILLS.put(30000069, new int[]{500004069});
        CONNECT_SKILLS.put(30000070, new int[]{500004070});
        CONNECT_SKILLS.put(30000071, new int[]{500004071});
        CONNECT_SKILLS.put(30000072, new int[]{500004072});
        CONNECT_SKILLS.put(30000073, new int[]{500004073});
        CONNECT_SKILLS.put(30000074, new int[]{500004074});
        CONNECT_SKILLS.put(30000075, new int[]{500004075});
        CONNECT_SKILLS.put(30000076, new int[]{500004076});
        CONNECT_SKILLS.put(30000077, new int[]{500004077});
        CONNECT_SKILLS.put(30000078, new int[]{500004078});
        CONNECT_SKILLS.put(30000079, new int[]{500004079});
        CONNECT_SKILLS.put(30000080, new int[]{500004080});
        CONNECT_SKILLS.put(30000081, new int[]{500004081});
        CONNECT_SKILLS.put(30000082, new int[]{500004082});
        CONNECT_SKILLS.put(30000083, new int[]{500004083});
        CONNECT_SKILLS.put(30000084, new int[]{500004084});
        CONNECT_SKILLS.put(30000085, new int[]{500004085});
        CONNECT_SKILLS.put(30000086, new int[]{500004086});
        CONNECT_SKILLS.put(30000087, new int[]{500004087});
        CONNECT_SKILLS.put(30000088, new int[]{500004088});
        CONNECT_SKILLS.put(30000089, new int[]{500004089});
        CONNECT_SKILLS.put(30000090, new int[]{500004090});
        CONNECT_SKILLS.put(30000091, new int[]{500004091});
        CONNECT_SKILLS.put(30000092, new int[]{500004092});
        CONNECT_SKILLS.put(30000093, new int[]{500004093});
        CONNECT_SKILLS.put(30000094, new int[]{500004094});
        CONNECT_SKILLS.put(30000095, new int[]{500004095});
        CONNECT_SKILLS.put(30000096, new int[]{500004096});
        CONNECT_SKILLS.put(30000097, new int[]{500004097});
        CONNECT_SKILLS.put(30000098, new int[]{500004098});
        CONNECT_SKILLS.put(30000099, new int[]{500004099});
        CONNECT_SKILLS.put(30000100, new int[]{500004100});
        CONNECT_SKILLS.put(30000101, new int[]{500004101});
        CONNECT_SKILLS.put(30000102, new int[]{500004102});
        CONNECT_SKILLS.put(30000103, new int[]{500004103});
        CONNECT_SKILLS.put(30000104, new int[]{500004104});
        CONNECT_SKILLS.put(30000105, new int[]{500004105});
        CONNECT_SKILLS.put(30000106, new int[]{500004106});
        CONNECT_SKILLS.put(30000107, new int[]{500004107});
        CONNECT_SKILLS.put(30000108, new int[]{500004108});
        CONNECT_SKILLS.put(30000109, new int[]{500004109});
        CONNECT_SKILLS.put(30000110, new int[]{500004110});
        CONNECT_SKILLS.put(30000111, new int[]{500004111});
        CONNECT_SKILLS.put(30000112, new int[]{500004112});
        CONNECT_SKILLS.put(30000113, new int[]{500004113});
        CONNECT_SKILLS.put(30000114, new int[]{500004114});
        CONNECT_SKILLS.put(30000115, new int[]{500004115});
        CONNECT_SKILLS.put(30000116, new int[]{500004116});
        CONNECT_SKILLS.put(30000117, new int[]{500004117});
        CONNECT_SKILLS.put(30000118, new int[]{500004118});
        CONNECT_SKILLS.put(30000119, new int[]{500004119});
        CONNECT_SKILLS.put(30000120, new int[]{500004120});
        CONNECT_SKILLS.put(30000121, new int[]{500004121});
        CONNECT_SKILLS.put(30000122, new int[]{500004122});
        CONNECT_SKILLS.put(30000123, new int[]{500004123});
        CONNECT_SKILLS.put(30000124, new int[]{500004124});
        CONNECT_SKILLS.put(30000125, new int[]{500004125});
        CONNECT_SKILLS.put(30000126, new int[]{500004126});
        CONNECT_SKILLS.put(30000127, new int[]{500004127});
        CONNECT_SKILLS.put(30000128, new int[]{500004128});
        CONNECT_SKILLS.put(30000129, new int[]{500004129});
        CONNECT_SKILLS.put(30000130, new int[]{500004130});
        CONNECT_SKILLS.put(30000131, new int[]{500004131});
        CONNECT_SKILLS.put(30000132, new int[]{500004132});
        CONNECT_SKILLS.put(30000133, new int[]{500004133});
        CONNECT_SKILLS.put(30000134, new int[]{500004134});
        CONNECT_SKILLS.put(30000135, new int[]{500004135});
        CONNECT_SKILLS.put(30000136, new int[]{500004136});
        CONNECT_SKILLS.put(30000137, new int[]{500004137});
        CONNECT_SKILLS.put(30000138, new int[]{500004138});
        CONNECT_SKILLS.put(30000139, new int[]{500004139});
        CONNECT_SKILLS.put(30000140, new int[]{500004140});
        CONNECT_SKILLS.put(30000141, new int[]{500004141});
        CONNECT_SKILLS.put(30000142, new int[]{500004142});
        CONNECT_SKILLS.put(30000143, new int[]{500004143});
        CONNECT_SKILLS.put(30000144, new int[]{500004144});
        CONNECT_SKILLS.put(30000145, new int[]{500004145});
        CONNECT_SKILLS.put(30000146, new int[]{500004146});
        CONNECT_SKILLS.put(30000147, new int[]{500004147});
        CONNECT_SKILLS.put(30000148, new int[]{500004148});
        CONNECT_SKILLS.put(30000149, new int[]{500004149});
        CONNECT_SKILLS.put(30000150, new int[]{500004150});
        CONNECT_SKILLS.put(30000151, new int[]{500004151});
        CONNECT_SKILLS.put(30000152, new int[]{500004152});
        CONNECT_SKILLS.put(30000153, new int[]{500004153});
        CONNECT_SKILLS.put(30000154, new int[]{500004154});
        CONNECT_SKILLS.put(30000155, new int[]{500004155});
        CONNECT_SKILLS.put(30000156, new int[]{500004156});
        CONNECT_SKILLS.put(30000157, new int[]{500004157});
        CONNECT_SKILLS.put(30000158, new int[]{500004158});
        CONNECT_SKILLS.put(30000159, new int[]{500004159});
        CONNECT_SKILLS.put(30000160, new int[]{500004160});
        CONNECT_SKILLS.put(30000161, new int[]{500004161});
        CONNECT_SKILLS.put(30000162, new int[]{500004162});
        CONNECT_SKILLS.put(30000163, new int[]{500004163});
        CONNECT_SKILLS.put(30000164, new int[]{500004164});
        CONNECT_SKILLS.put(30000165, new int[]{500004165});
        CONNECT_SKILLS.put(30000166, new int[]{500004166});
        CONNECT_SKILLS.put(30000167, new int[]{500004167});
        CONNECT_SKILLS.put(30000168, new int[]{500004168});
        CONNECT_SKILLS.put(30000169, new int[]{500004169});
        CONNECT_SKILLS.put(30000170, new int[]{500004170});
        CONNECT_SKILLS.put(30000171, new int[]{500004171});
        CONNECT_SKILLS.put(30000172, new int[]{500004172});
        CONNECT_SKILLS.put(30000173, new int[]{500004173});
        CONNECT_SKILLS.put(30000174, new int[]{500004174});
        CONNECT_SKILLS.put(30000175, new int[]{500004175});
        CONNECT_SKILLS.put(30000176, new int[]{500004176});
        CONNECT_SKILLS.put(30000177, new int[]{500004177});
        CONNECT_SKILLS.put(30000178, new int[]{500004178});
        CONNECT_SKILLS.put(30000179, new int[]{500004179});
        CONNECT_SKILLS.put(30000180, new int[]{500004180});
        CONNECT_SKILLS.put(30000181, new int[]{500004181});
        CONNECT_SKILLS.put(30000182, new int[]{500004182});
        CONNECT_SKILLS.put(30000183, new int[]{500004183});
        CONNECT_SKILLS.put(30000184, new int[]{500004184});
        CONNECT_SKILLS.put(30000185, new int[]{500004185});
        CONNECT_SKILLS.put(30000186, new int[]{500004186});
        CONNECT_SKILLS.put(30000187, new int[]{500004187});
        CONNECT_SKILLS.put(30000188, new int[]{500004188});
        CONNECT_SKILLS.put(30000189, new int[]{500004189});
        CONNECT_SKILLS.put(30000190, new int[]{500004190});
        CONNECT_SKILLS.put(30000191, new int[]{500004191});
        CONNECT_SKILLS.put(30000192, new int[]{500004192});
        CONNECT_SKILLS.put(30000193, new int[]{500004193});
        CONNECT_SKILLS.put(30000194, new int[]{500004194});
        CONNECT_SKILLS.put(30000195, new int[]{500004195});
        CONNECT_SKILLS.put(30000196, new int[]{500004196});
        CONNECT_SKILLS.put(30000197, new int[]{500004197});
        CONNECT_SKILLS.put(30000198, new int[]{500004198});
        CONNECT_SKILLS.put(30000199, new int[]{500004199});
        CONNECT_SKILLS.put(30000209, new int[]{500004205});
        CONNECT_SKILLS.put(30000210, new int[]{500004206});
        CONNECT_SKILLS.put(30000211, new int[]{500004207});
        CONNECT_SKILLS.put(30000212, new int[]{500004208});
        CONNECT_SKILLS.put(40000000, new int[]{500001000});
        CONNECT_SKILLS.put(40000001, new int[]{500001005});
        CONNECT_SKILLS.put(40000002, new int[]{500001015,500001016});
        CONNECT_SKILLS.put(40000003, new int[]{500001017,500001018});
        CONNECT_SKILLS.put(40000004, new int[]{500001019,500001020});
        CONNECT_SKILLS.put(40000005, new int[]{500001021});
        CONNECT_SKILLS.put(40000006, new int[]{500001022});
        CONNECT_SKILLS.put(40000007, new int[]{500001023});
        CONNECT_SKILLS.put(40000008, new int[]{500001024});
        CONNECT_SKILLS.put(40000009, new int[]{500001026});
        CONNECT_SKILLS.put(40000010, new int[]{500001028});
        CONNECT_SKILLS.put(40000011, new int[]{500001030});
        CONNECT_SKILLS.put(40000012, new int[]{500001032});
        CONNECT_SKILLS.put(40000013, new int[]{500001034});
        CONNECT_SKILLS.put(40000014, new int[]{500001036});
        CONNECT_SKILLS.put(40000015, new int[]{500001037});
        CONNECT_SKILLS.put(40000016, new int[]{500001038});
        CONNECT_SKILLS.put(40000017, new int[]{500001039});
        CONNECT_SKILLS.put(40000018, new int[]{500001040});
        CONNECT_SKILLS.put(40000019, new int[]{500001041});
        CONNECT_SKILLS.put(40000020, new int[]{500001042});
        CONNECT_SKILLS.put(40000021, new int[]{500001043});
        CONNECT_SKILLS.put(40000022, new int[]{500001044});
        CONNECT_SKILLS.put(40000023, new int[]{500001045});
        CONNECT_SKILLS.put(40000024, new int[]{500001048});
        CONNECT_SKILLS.put(40000025, new int[]{500001051});
        CONNECT_SKILLS.put(40000026, new int[]{500001054});
        CONNECT_SKILLS.put(40000027, new int[]{500001057});
        CONNECT_SKILLS.put(40000028, new int[]{500001060});
        CONNECT_SKILLS.put(40000029, new int[]{500001063});
        CONNECT_SKILLS.put(40000030, new int[]{500001064});
        CONNECT_SKILLS.put(40000031, new int[]{500001065});
        CONNECT_SKILLS.put(40000032, new int[]{500001066});
        CONNECT_SKILLS.put(40000033, new int[]{500001067});
        CONNECT_SKILLS.put(40000034, new int[]{500001068});
        CONNECT_SKILLS.put(40000035, new int[]{500001070});
        CONNECT_SKILLS.put(40000036, new int[]{500001072});
        CONNECT_SKILLS.put(40000037, new int[]{500001074});
        CONNECT_SKILLS.put(40000038, new int[]{500001076});
        CONNECT_SKILLS.put(40000039, new int[]{500001078});
        CONNECT_SKILLS.put(40000040, new int[]{500001080});
        CONNECT_SKILLS.put(40000041, new int[]{500001106});
        CONNECT_SKILLS.put(40000042, new int[]{500001107});
        CONNECT_SKILLS.put(40000043, new int[]{500001110});
        CONNECT_SKILLS.put(40000044, new int[]{500001113});
        CONNECT_SKILLS.put(40000045, new int[]{500001116});
        CONNECT_SKILLS.put(40000046, new int[]{500001119});
        CONNECT_SKILLS.put(40000047, new int[]{500001121});
        CONNECT_SKILLS.put(40000048, new int[]{500001123});
        CONNECT_SKILLS.put(40000050, new int[]{500001139});
        CONNECT_SKILLS.put(40000051, new int[]{500001140});
        CONNECT_SKILLS.put(40000052, new int[]{500001141});
        CONNECT_SKILLS.put(40000053, new int[]{500001142});
        CONNECT_SKILLS.put(20000038, new int[]{101141000,101141006,101141012,101141001,101141003,101141008,101141009});
        CONNECT_SKILLS.put(20000088, new int[]{101141017,101141014,101141015,101141019});
        CONNECT_SKILLS.put(20000138, new int[]{101141023,101141021,101141022,101141024});
        CONNECT_SKILLS.put(20000184, new int[]{101141029,101141026,101141033,101140034,101141027,101141030,101141031});

        // [VSkill-6th] 上线日志：静态映射装载完成，供 isSixthJobSkill 精确判定使用。
        // 依据：TMS282 HexaMatrixConstants.java:34-72 全量 connectSkill；此处复用同一张表，避免段号误判。
        for (var entry : CONNECT_SKILLS.entrySet()) {
            int[] skills = entry.getValue();
            for (int sid : skills) {
                SIXTH_JOB_SKILL_IDS.add(sid);
            }
            // 只识别一对一主动技能核心，不将精通、强化、通用或辅助形态当作独立授予。
            if (entry.getKey() / 1_000_000 == 10 && skills.length == 1) {
                ACTIVE_CORES.merge(skills[0], entry.getKey(), (a, b) -> 0);
            }
        }
        log.info("[VSkill-6th] HEXA connectSkill 映射装载完成：core条目={}, 6转技能ID={}", CONNECT_SKILLS.size(), SIXTH_JOB_SKILL_IDS.size());
    }

    /**
     * [VSkill-6th] 精确判定 6 转技能 ID。
     * 原理：197 原版 isVSkill(SkillConstants.java:5719/Skill.java:862) 仅覆盖 40000-40005，
     * 6 转走 HexaMatrixConstants 独立段；本次授权全职业移植，统一并入 VSkill 判定体系。
     * 用全量 connectSkill 集合精确匹配，避免按 id/10000 段号粗判误伤普通技能（零回归）。
     */
    public static boolean isSixthJobSkill(int skillId) {
        return SIXTH_JOB_SKILL_IDS.contains(skillId);
    }

    /** 唯一对应的六转主动核心。非主动技能或有歧义时返回 0。 */
    public static int activeCoreId(int skillId) {
        return ACTIVE_CORES.getOrDefault(skillId, 0);
    }

    /** 取 core 对应的全部 connectSkill；无映射返回空数组（防御：客户端可能发未登记 coreId）。 */
    public static int[] getConnectSkills(int coreId) {
        int[] v = CONNECT_SKILLS.get(coreId);
        return v == null ? new int[0] : v.clone();
    }

    /** 取 core 对应的主 connectSkill（列表第一个）；无映射返回 0。 */
    public static int getPrimaryConnectSkill(int coreId) {
        int[] v = CONNECT_SKILLS.get(coreId);
        return v == null || v.length == 0 ? 0 : v[0];
    }

    /** 属性核心 ID → preset 槽位（50000000→0 / 50000001→1 / 50000002→2；其它归 0）。 */
    public static int getStatPreset(int coreId) {
        if (coreId == STAT_CORE_ID_1) {
            return 1;
        }
        if (coreId == STAT_CORE_ID_2) {
            return 2;
        }
        return 0;
    }

    /** 映射条目数（诊断/日志用）。 */
    public static int size() {
        return CONNECT_SKILLS.size();
    }

    private HexaMatrixConstants() {
    }
}
