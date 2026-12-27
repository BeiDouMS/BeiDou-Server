package org.gms.constants.game;

import org.gms.client.Disease;
import org.gms.client.Job;
import org.gms.config.GameConfig;
import org.gms.constants.id.MapId;
import org.gms.constants.skills.Aran;
import org.gms.constants.skills.Beginner;
import org.gms.constants.skills.Evan;
import org.gms.constants.skills.Legend;
import org.gms.constants.skills.Noblesse;
import org.gms.provider.*;
import org.gms.provider.wz.WZFiles;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.MapleMap;
import org.gms.server.quest.Quest;
import org.gms.util.Pair;

import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.util.*;

/*
 * @author kevintjuh93
 * @author Ronan
 */
public class GameConstants {
    public static String[] WORLD_NAMES = {"Scania", "Bera", "Broa", "Windia", "Khaini", "Bellocan", "Mardia", "Kradia", "Yellonde", "Demethos", "Galicia", "El Nido", "Zenith", "Arcenia", "Kastia", "Judis", "Plana", "Kalluna", "Stius", "Croa", "Medere"};
    public static final String[] stats = {"tuc", "reqLevel", "reqJob", "reqSTR", "reqDEX", "reqINT", "reqLUK", "reqPOP", "cash", "cursed", "success", "setItemID", "equipTradeBlock", "durability", "randOption", "randStat", "masterLevel", "reqSkillLevel", "elemDefault", "incRMAS", "incRMAF", "incRMAI", "incRMAL", "canLevel", "skill", "charmEXP"};
    /**
     * 角色槽硬上限。
     * 受三重字节上限约束：服务端 {@code characterSlots} 为 Java {@code byte}、客户端以 {@code int8_t} 读取 CHARLIST 角色数、
     * DB 列 {@code accounts.characterslots} 为 {@code TINYINT(2)}（有符号，最大 127）。
     * 任意一处超过 127 都会令 {@code writeByte}/{@code read_byte} 有符号回绕，导致 CHARLIST 解析失败，故统一封顶 127。
     */
    public static final int MAX_CHARACTER_SLOTS = 127;

    /**
     * 好友默认分组名。
     * <p>BeiDou 客户端未本地化该 C++ 字面量，加好友时发来的默认分组即为此值 {@code "Default Group"}，
     * 而非可翻译的 UI 文案。服务端内存项与 buddies 表落库需统一引用本常量，避免与客户端发来的分组名
     * 不一致时落入 {@code changeGroup} 静默分支，导致"加别人不行"。</p>
     */
    public static final String DEFAULT_BUDDY_GROUP = "Default Group";
    public static final int[] CASH_DATA = new int[]{50200004, 50200069, 50200117, 50100008, 50000047};

    // Ronan's rates upgrade system
    private static final int[] DROP_RATE_GAIN = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14};
    private static final int[] MESO_RATE_GAIN = {1, 3, 6, 10, 15, 21, 28, 36, 45, 55, 66, 78, 91, 105};
    private static final int[] EXP_RATE_GAIN = {1, 2, 3, 5, 8, 13, 21, 34, 55, 89, 144, 233, 377, 610};    //fibonacci :3

    private final static Map<Integer, String> jobNames = new HashMap<>();
    private final static NumberFormat nfParser = NumberFormat.getInstance(GameConfig.getServerBoolean("use_unit_price_with_comma") ? Locale.FRANCE : Locale.UK);

    public static final Disease[] CPQ_DISEASES = {Disease.SLOW, Disease.SEDUCE, Disease.STUN, Disease.POISON,
            Disease.SEAL, Disease.DARKNESS, Disease.WEAKEN, Disease.CURSE};

    public static final int MAX_FIELD_MOB_DAMAGE = getMaxObstacleMobDamageFromWz() * 2;

    public static int getPlayerBonusDropRate(int slot) {
        return (DROP_RATE_GAIN[slot]);
    }

    public static int getPlayerBonusMesoRate(int slot) {
        return (MESO_RATE_GAIN[slot]);
    }

    public static int getPlayerBonusExpRate(int slot) {
        return (EXP_RATE_GAIN[slot]);
    }

    // "goto" command for players
    public static final Map<String, Integer> GOTO_TOWNS = new HashMap<>() {{
        put("southperry", MapId.SOUTHPERRY);
        put("amherst", MapId.AMHERST);
        put("henesys", MapId.HENESYS);
        put("ellinia", MapId.ELLINIA);
        put("perion", MapId.PERION);
        put("kerning", MapId.KERNING_CITY);
        put("lith", MapId.LITH_HARBOUR);
        put("sleepywood", MapId.SLEEPYWOOD);
        put("florina", MapId.FLORINA_BEACH);
        put("nautilus", MapId.NAUTILUS_HARBOR);
        put("ereve", MapId.EREVE);
        put("rien", MapId.RIEN);
        put("orbis", MapId.ORBIS);
        put("happy", MapId.HAPPYVILLE);
        put("elnath", MapId.EL_NATH);
        put("ludi", MapId.LUDIBRIUM);
        put("aqua", MapId.AQUARIUM);
        put("leafre", MapId.LEAFRE);
        put("mulung", MapId.MU_LUNG);
        put("herb", MapId.HERB_TOWN);
        put("omega", MapId.OMEGA_SECTOR);
        put("kft", MapId.KOREAN_FOLK_TOWN);
        put("ellin", MapId.ELLIN_FOREST);
        put("nlc", MapId.NEW_LEAF_CITY);
        put("showa", MapId.SHOWA_TOWN);
        put("shrine", MapId.MUSHROOM_SHRINE);
        put("ariant", MapId.ARIANT);
        put("magatia", MapId.MAGATIA);
        put("singapore", MapId.SINGAPORE);
        put("quay", MapId.BOAT_QUAY_TOWN);
        put("kampung", MapId.KAMPUNG_VILLAGE);
        put("amoria", MapId.AMORIA);
        put("temple", MapId.TEMPLE_OF_TIME);
        put("square", MapId.KERNING_SQUARE);
        put("neo", MapId.NEO_CITY);
        put("mushking", MapId.MUSHROOM_KINGDOM);
    }};

    // "goto" command for only-GMs
    public static final Map<String, Integer> GOTO_AREAS = new HashMap<>() {{
        put("gmmap", MapId.GM_MAP);
        put("excavation", MapId.EXCAVATION_SITE);
        put("mushmom", MapId.SOMEONE_ELSES_HOUSE);
        put("griffey", MapId.GRIFFEY_FOREST);
        put("manon", MapId.MANONS_FOREST);
        put("horseman", MapId.HOLLOWED_GROUND);
        put("balrog", MapId.CURSED_SANCTUARY);
        put("zakum", MapId.DOOR_TO_ZAKUM);
        put("papu", MapId.ORIGIN_OF_CLOCKTOWER);
        put("guild", MapId.GUILD_HQ);
        put("skelegon", MapId.DRAGON_NEST_LEFT_BEHIND);
        put("hpq", MapId.HENESYS_PARK);
        put("pianus", MapId.CAVE_OF_PIANUS);
        put("horntail", MapId.ENTRANCE_TO_HORNTAILS_CAVE);
        put("pinkbean", MapId.FORGOTTEN_TWILIGHT);
        put("keep", MapId.CRIMSONWOOD_KEEP);
        put("dojo", MapId.MU_LUNG_DOJO_HALL);
        put("bosspq", MapId.EXCLUSIVE_TRAINING_CENTER);
        put("fm", MapId.FM_ENTRANCE);
    }};

    public static final List<String> GAME_SONGS = new ArrayList<>(170) {{
        add("Jukebox/Congratulation");
        add("Bgm00/SleepyWood");
        add("Bgm00/FloralLife");
        add("Bgm00/GoPicnic");
        add("Bgm00/Nightmare");
        add("Bgm00/RestNPeace");
        add("Bgm01/AncientMove");
        add("Bgm01/MoonlightShadow");
        add("Bgm01/WhereTheBarlogFrom");
        add("Bgm01/CavaBien");
        add("Bgm01/HighlandStar");
        add("Bgm01/BadGuys");
        add("Bgm02/MissingYou");
        add("Bgm02/WhenTheMorningComes");
        add("Bgm02/EvilEyes");
        add("Bgm02/JungleBook");
        add("Bgm02/AboveTheTreetops");
        add("Bgm03/Subway");
        add("Bgm03/Elfwood");
        add("Bgm03/BlueSky");
        add("Bgm03/Beachway");
        add("Bgm03/SnowyVillage");
        add("Bgm04/PlayWithMe");
        add("Bgm04/WhiteChristmas");
        add("Bgm04/UponTheSky");
        add("Bgm04/ArabPirate");
        add("Bgm04/Shinin'Harbor");
        add("Bgm04/WarmRegard");
        add("Bgm05/WolfWood");
        add("Bgm05/DownToTheCave");
        add("Bgm05/AbandonedMine");
        add("Bgm05/MineQuest");
        add("Bgm05/HellGate");
        add("Bgm06/FinalFight");
        add("Bgm06/WelcomeToTheHell");
        add("Bgm06/ComeWithMe");
        add("Bgm06/FlyingInABlueDream");
        add("Bgm06/FantasticThinking");
        add("Bgm07/WaltzForWork");
        add("Bgm07/WhereverYouAre");
        add("Bgm07/FunnyTimeMaker");
        add("Bgm07/HighEnough");
        add("Bgm07/Fantasia");
        add("Bgm08/LetsMarch");
        add("Bgm08/ForTheGlory");
        add("Bgm08/FindingForest");
        add("Bgm08/LetsHuntAliens");
        add("Bgm08/PlotOfPixie");
        add("Bgm09/DarkShadow");
        add("Bgm09/TheyMenacingYou");
        add("Bgm09/FairyTale");
        add("Bgm09/FairyTalediffvers");
        add("Bgm09/TimeAttack");
        add("Bgm10/Timeless");
        add("Bgm10/TimelessB");
        add("Bgm10/BizarreTales");
        add("Bgm10/TheWayGrotesque");
        add("Bgm10/Eregos");
        add("Bgm11/BlueWorld");
        add("Bgm11/Aquarium");
        add("Bgm11/ShiningSea");
        add("Bgm11/DownTown");
        add("Bgm11/DarkMountain");
        add("Bgm12/AquaCave");
        add("Bgm12/DeepSee");
        add("Bgm12/WaterWay");
        add("Bgm12/AcientRemain");
        add("Bgm12/RuinCastle");
        add("Bgm12/Dispute");
        add("Bgm13/CokeTown");
        add("Bgm13/Leafre");
        add("Bgm13/Minar'sDream");
        add("Bgm13/AcientForest");
        add("Bgm13/TowerOfGoddess");
        add("Bgm14/DragonLoad");
        add("Bgm14/HonTale");
        add("Bgm14/CaveOfHontale");
        add("Bgm14/DragonNest");
        add("Bgm14/Ariant");
        add("Bgm14/HotDesert");
        add("Bgm15/MureungHill");
        add("Bgm15/MureungForest");
        add("Bgm15/WhiteHerb");
        add("Bgm15/Pirate");
        add("Bgm15/SunsetDesert");
        add("Bgm16/Duskofgod");
        add("Bgm16/FightingPinkBeen");
        add("Bgm16/Forgetfulness");
        add("Bgm16/Remembrance");
        add("Bgm16/Repentance");
        add("Bgm16/TimeTemple");
        add("Bgm17/MureungSchool1");
        add("Bgm17/MureungSchool2");
        add("Bgm17/MureungSchool3");
        add("Bgm17/MureungSchool4");
        add("Bgm18/BlackWing");
        add("Bgm18/DrillHall");
        add("Bgm18/QueensGarden");
        add("Bgm18/RaindropFlower");
        add("Bgm18/WolfAndSheep");
        add("Bgm19/BambooGym");
        add("Bgm19/CrystalCave");
        add("Bgm19/MushCatle");
        add("Bgm19/RienVillage");
        add("Bgm19/SnowDrop");
        add("Bgm20/GhostShip");
        add("Bgm20/NetsPiramid");
        add("Bgm20/UnderSubway");
        add("Bgm21/2021year");
        add("Bgm21/2099year");
        add("Bgm21/2215year");
        add("Bgm21/2230year");
        add("Bgm21/2503year");
        add("Bgm21/KerningSquare");
        add("Bgm21/KerningSquareField");
        add("Bgm21/KerningSquareSubway");
        add("Bgm21/TeraForest");
        add("BgmEvent/FunnyRabbit");
        add("BgmEvent/FunnyRabbitFaster");
        add("BgmEvent/wedding");
        add("BgmEvent/weddingDance");
        add("BgmEvent/wichTower");
        add("BgmGL/amoria");
        add("BgmGL/Amorianchallenge");
        add("BgmGL/chapel");
        add("BgmGL/cathedral");
        add("BgmGL/Courtyard");
        add("BgmGL/CrimsonwoodKeep");
        add("BgmGL/CrimsonwoodKeepInterior");
        add("BgmGL/GrandmastersGauntlet");
        add("BgmGL/HauntedHouse");
        add("BgmGL/NLChunt");
        add("BgmGL/NLCtown");
        add("BgmGL/NLCupbeat");
        add("BgmGL/PartyQuestGL");
        add("BgmGL/PhantomForest");
        add("BgmJp/Feeling");
        add("BgmJp/BizarreForest");
        add("BgmJp/Hana");
        add("BgmJp/Yume");
        add("BgmJp/Bathroom");
        add("BgmJp/BattleField");
        add("BgmJp/FirstStepMaster");
        add("BgmMY/Highland");
        add("BgmMY/KualaLumpur");
        add("BgmSG/BoatQuay_field");
        add("BgmSG/BoatQuay_town");
        add("BgmSG/CBD_field");
        add("BgmSG/CBD_town");
        add("BgmSG/Ghostship");
        add("BgmUI/ShopBgm");
        add("BgmUI/Title");
    }};

    // MapleStory default keyset
    private static final int[] DEFAULT_KEY = {18, 65, 2, 23, 3, 4, 5, 6, 16, 17, 19, 25, 26, 27, 31, 34, 35, 37, 38, 40, 43, 44, 45, 46, 50, 56, 59, 60, 61, 62, 63, 64, 57, 48, 29, 7, 24, 33, 41, 39};
    private static final int[] DEFAULT_TYPE = {4, 6, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 5, 5, 4, 4, 5, 6, 6, 6, 6, 6, 6, 5, 4, 5, 4, 4, 4, 4, 4};
    private static final int[] DEFAULT_ACTION = {0, 106, 10, 1, 12, 13, 18, 24, 8, 5, 4, 19, 14, 15, 2, 17, 11, 3, 20, 16, 9, 50, 51, 6, 7, 53, 100, 101, 102, 103, 104, 105, 54, 22, 52, 21, 25, 26, 23, 27};

    // HeavenMS custom keyset
    private static final int[] CUSTOM_KEY = {2, 3, 4, 5, 31, 56, 59, 32, 42, 6, 17, 29, 30, 41, 50, 60, 61, 62, 63, 64, 65, 16, 7, 9, 13, 8};
    private static final int[] CUSTOM_TYPE = {4, 4, 4, 4, 5, 5, 6, 5, 5, 4, 4, 4, 5, 4, 4, 6, 6, 6, 6, 6, 6, 4, 4, 4, 4, 4};
    private static final int[] CUSTOM_ACTION = {1, 0, 3, 2, 53, 54, 100, 52, 51, 19, 5, 9, 50, 7, 22, 101, 102, 103, 104, 105, 106, 8, 17, 26, 20, 4};

    public static int[] getCustomKey(boolean customKeyset) {
        return (customKeyset ? CUSTOM_KEY : DEFAULT_KEY);
    }

    public static int[] getCustomType(boolean customKeyset) {
        return (customKeyset ? CUSTOM_TYPE : DEFAULT_TYPE);
    }

    public static int[] getCustomAction(boolean customKeyset) {
        return (customKeyset ? CUSTOM_ACTION : DEFAULT_ACTION);
    }

    private static final int[] mobHpVal = {0, 15, 20, 25, 35, 50, 65, 80, 95, 110, 125, 150, 175, 200, 225, 250, 275, 300, 325, 350,
            375, 405, 435, 465, 495, 525, 580, 650, 720, 790, 900, 990, 1100, 1200, 1300, 1400, 1500, 1600, 1700, 1800,
            1900, 2000, 2100, 2200, 2300, 2400, 2520, 2640, 2760, 2880, 3000, 3200, 3400, 3600, 3800, 4000, 4300, 4600, 4900, 5200,
            5500, 5900, 6300, 6700, 7100, 7500, 8000, 8500, 9000, 9500, 10000, 11000, 12000, 13000, 14000, 15000, 17000, 19000, 21000, 23000,
            25000, 27000, 29000, 31000, 33000, 35000, 37000, 39000, 41000, 43000, 45000, 47000, 49000, 51000, 53000, 55000, 57000, 59000, 61000, 63000,
            65000, 67000, 69000, 71000, 73000, 75000, 77000, 79000, 81000, 83000, 85000, 89000, 91000, 93000, 95000, 97000, 99000, 101000, 103000,
            105000, 107000, 109000, 111000, 113000, 115000, 118000, 120000, 125000, 130000, 135000, 140000, 145000, 150000, 155000, 160000, 165000, 170000, 175000, 180000,
            185000, 190000, 195000, 200000, 205000, 210000, 215000, 220000, 225000, 230000, 235000, 240000, 250000, 260000, 270000, 280000, 290000, 300000, 310000, 320000,
            330000, 340000, 350000, 360000, 370000, 380000, 390000, 400000, 410000, 420000, 430000, 440000, 450000, 460000, 470000, 480000, 490000, 500000, 510000, 520000,
            530000, 550000, 570000, 590000, 610000, 630000, 650000, 670000, 690000, 710000, 730000, 750000, 770000, 790000, 810000, 830000, 850000, 870000, 890000, 910000};

    public static String getJobName(int jobid) {
        if (Job.isCannoneer(jobid) || Job.isPathfinder(jobid) || Job.isMercedes(jobid)
                || jobid == Job.WIND_ARCHER_BEGINNER.getId()) return Job.getById(jobid).getName();
        String name = jobNames.get(jobid);

        if (name == null) {
            Job job = Job.getById(jobid);

            if (job != null) {
                name = job.name().toLowerCase();
                name = name.replaceAll("[*0-9]", "");
                name = name.substring(0, 1).toUpperCase() + name.substring(1);
            } else {
                name = "";
            }

            jobNames.put(jobid, name);
        }

        return name;
    }

    public static int getJobUpgradeLevelRange(int jobbranch) {
        return JobProgression.levelRange(jobbranch);
    }

    public static int getChangeJobSpUpgrade(int jobbranch) {
        return JobProgression.spUpgrade(jobbranch);
    }

    public static boolean isHallOfFameMap(int mapid) {
        switch (mapid) {
            case MapId.HALL_OF_WARRIORS:     // warrior
            case MapId.HALL_OF_MAGICIANS:     // magician
            case MapId.HALL_OF_BOWMEN:     // bowman
            case MapId.HALL_OF_THIEVES:     // thief
            case MapId.NAUTILUS_TRAINING_ROOM:     // pirate
            case MapId.KNIGHTS_CHAMBER:     // cygnus
            case MapId.KNIGHTS_CHAMBER_LARGE:     // other cygnus
            case MapId.KNIGHTS_CHAMBER_2:     // cygnus 2nd floor
            case MapId.KNIGHTS_CHAMBER_3:     // cygnus 3rd floor (beginners)
            case MapId.PALACE_OF_THE_MASTER:     // aran
                return true;

            default:
                return false;
        }
    }

    public static boolean isPodiumHallOfFameMap(int mapid) {
        switch (mapid) {
            case MapId.HALL_OF_WARRIORS:
            case MapId.HALL_OF_MAGICIANS:     // magician
            case MapId.HALL_OF_BOWMEN:     // bowman
            case MapId.HALL_OF_THIEVES:     // thief
            case MapId.NAUTILUS_TRAINING_ROOM:     // pirate
                return true;

            default:
                return false;
        }
    }

    public static byte getHallOfFameBranch(Job job, int mapid) {
        if (!isHallOfFameMap(mapid)) {
            return (byte) (26 + 4 * (mapid / 100000000));   // custom, 400 pnpcs available per continent
        }

        if (job.isA(Job.WARRIOR)) {
            return 10;
        } else if (job.isA(Job.MAGICIAN)) {
            return 11;
        } else if (job.isA(Job.BOWMAN)) {
            return 12;
        } else if (job.isA(Job.THIEF)) {
            return 13;
        } else if (job.isA(Job.PIRATE)) {
            return 14;
        } else if (job.isA(Job.DAWNWARRIOR1)) {
            return 15;
        } else if (job.isA(Job.BLAZEWIZARD1)) {
            return 16;
        } else if (job.isA(Job.WINDARCHER1)) {
            return 17;
        } else if (job.isA(Job.NIGHTWALKER1)) {
            return 18;
        } else if (job.isA(Job.THUNDERBREAKER1)) {
            return 19;
        } else if (job.isA(Job.ARAN1)) {
            return 20;
        } else if (job.isA(Job.EVAN1)) {
            return 21;
        } else if (job.isA(Job.BEGINNER)) {
            return 22;
        } else if (job.isA(Job.NOBLESSE)) {
            return 23;
        } else if (job.isA(Job.LEGEND)) {
            return 24;
        } else {
            return 25;
        }
    }

    public static int getOverallJobRankByScriptId(int scriptId) {
        int branch = (scriptId / 100) % 100;

        if (branch < 26) {
            return (scriptId % 100) + 1;
        } else {
            return ((scriptId - 2600) % 400) + 1;
        }
    }

    public static boolean canPnpcBranchUseScriptId(byte branch, int scriptId) {
        scriptId /= 100;
        scriptId %= 100;

        if (branch < 26) {
            return branch == scriptId;
        } else {
            return scriptId >= branch && scriptId < branch + 4;
        }
    }

    public static int getHallOfFameMapid(Job job) {
        int jobid = job.getId();

        if (isCygnus(jobid)) {
            return MapId.KNIGHTS_CHAMBER;
        } else if (isAran(jobid)) {
            return MapId.PALACE_OF_THE_MASTER;
        } else {
            if (job.isA(Job.WARRIOR)) {
                return MapId.HALL_OF_WARRIORS;
            } else if (job.isA(Job.MAGICIAN)) {
                return MapId.HALL_OF_MAGICIANS;
            } else if (job.isA(Job.BOWMAN)) {
                return MapId.HALL_OF_BOWMEN;
            } else if (job.isA(Job.THIEF)) {
                return MapId.HALL_OF_THIEVES;
            } else if (job.isA(Job.PIRATE)) {
                return MapId.NAUTILUS_TRAINING_ROOM;
            } else {
                return MapId.KNIGHTS_CHAMBER_2;   // beginner explorers are allotted with the Cygnus, available map lul
            }
        }
    }

    /** 与客户端 Job::change_job 一致。职业阶段用于等级和 SP 上限，与龙神技能书编号分开。 */
    static final class JobProgression {
        private static final int[] LEVEL_RANGES = {1, 20, 60, 110, 190};
        private static final int[] SP_UPGRADES = {0, 1, 2, 3, 6};

        private JobProgression() {}

        static int branch(int jobId) {
            // 双刀 431、432 同属二转。按尾号计算会让 433、434 超出上面两张表。
            return switch (jobId) {
                case 2001, 2002 -> 0;
                case 301, 430, 501, 2200 -> 1;
                case 431, 432, 2210, 2211, 2212 -> 2;
                case 433, 2213, 2214, 2215 -> 3;
                case 434, 2216, 2217, 2218 -> 4;
                default -> {
                    if (jobId % 1000 == 0) yield 0;
                    if (jobId % 100 == 0) yield 1;
                    yield 2 + jobId % 10;
                }
            };
        }

        static int levelRange(int branch) {
            return LEVEL_RANGES[branch];
        }

        static int spUpgrade(int branch) {
            return SP_UPGRADES[branch];
        }

        static int skillBook(int jobId) {
            return jobId >= 2210 && jobId <= 2218 ? jobId - 2209 : 0;
        }
    }

    public static int getJobBranch(Job job) {
        return JobProgression.branch(job.getId());
    }

    public static int getJobMaxLevel(Job job) {
        int jobBranch = getJobBranch(job);

        switch (jobBranch) {
            case 0:
                return 10;   // beginner

            case 1:
                return 30;   // 1st job

            case 2:
                return 70;   // 2nd job

            case 3:
                return 120;   // 3rd job

            default:
                // 4th job：骑士团与其余职业统一 200（配合四转技能资源导入）
                return 200;
        }
    }

    public static int getSkillBook(final int job) {
        return JobProgression.skillBook(job);
    }

    public static boolean isAranSkills(final int skill) {
        return Aran.FULL_SWING == skill || Aran.OVER_SWING == skill || Aran.COMBO_TEMPEST == skill || Aran.COMBO_FENRIR == skill || Aran.COMBO_DRAIN == skill
                || Aran.HIDDEN_FULL_DOUBLE == skill || Aran.HIDDEN_FULL_TRIPLE == skill || Aran.HIDDEN_OVER_DOUBLE == skill || Aran.HIDDEN_OVER_TRIPLE == skill
                || Aran.COMBO_SMASH == skill || Aran.DOUBLE_SWING == skill || Aran.TRIPLE_SWING == skill;
    }

    public static boolean isHiddenSkills(final int skill) {
        return Aran.HIDDEN_FULL_DOUBLE == skill || Aran.HIDDEN_FULL_TRIPLE == skill || Aran.HIDDEN_OVER_DOUBLE == skill || Aran.HIDDEN_OVER_TRIPLE == skill;
    }

    // 轮回碑石：英雄之回声（1005 系）旧键位/宏残留需清理；轮回技能 1021 系已放开 hidden，不再列入隐藏。
    public static boolean isLegacyEchoSkill(final int skill) {
        return skill == Beginner.ECHO_OF_HERO || skill == Noblesse.ECHO_OF_HERO
                || skill == Legend.ECHO_OF_HERO || skill == Evan.ECHO_OF_HERO;
    }

    public static boolean isCygnus(final int job) {
        return job / 1000 == 1;
    }

    public static boolean isAran(final int job) {
        return job == 2000 || (job >= 2100 && job <= 2112);
    }

    private static boolean isInBranchJobTree(int skillJobId, int jobId, int branchType) {
        int branch = (int) (Math.pow(10, branchType));

        int skillBranch = (skillJobId / branch) * branch;
        int jobBranch = (jobId / branch) * branch;

        return skillBranch == jobBranch;
    }

    private static boolean hasDivergedBranchJobTree(int skillJobId, int jobId, int branchType) {
        int branch = (int) (Math.pow(10, branchType));

        int skillBranch = skillJobId / branch;
        int jobBranch = jobId / branch;

        return skillBranch != jobBranch && skillBranch % 10 != 0;
    }

    public static boolean isInJobTree(int skillId, int jobId) {
        int skillJob = skillId / 10000;

        // 2000、2001、2002 都在 20xx 范围内，不能靠十位前缀判断共享新手书。
        if (skillJob == 2002) return jobId == 2002 || Job.isMercedes(jobId);
        if (Job.isMercedes(skillJob)) return Job.isMercedes(jobId) && skillJob <= jobId;
        if (jobId == 2002 || Job.isMercedes(jobId)) return false;
        // 301 仍可穿弓手装备，但普通弓手、弩手与古迹猎人不共享职业技能。
        if (Job.isPathfinder(skillJob)) return Job.isPathfinder(jobId) && skillJob <= jobId;
        if (Job.isPathfinder(jobId) && skillJob / 100 == 3) return false;
        // 火炮手从 501 起独立，不能按百位同时继承 500，反向也不向其他海盗开放。
        if (Job.isCannoneer(skillJob)) return Job.isCannoneer(jobId) && skillJob <= jobId;
        if (Job.isCannoneer(jobId) && skillJob / 100 == 5) return false;

        if (!isInBranchJobTree(skillJob, jobId, 0)) {
            for (int i = 1; i <= 3; i++) {
                if (hasDivergedBranchJobTree(skillJob, jobId, i)) {
                    return false;
                }
                if (isInBranchJobTree(skillJob, jobId, i)) {
                    return (skillJob <= jobId);
                }
            }
        } else {
            return (skillJob <= jobId);
        }

        return false;
    }

    public static boolean isPqSkill(final int skill) {
        return (skill >= 20000014 && skill <= 20000018) || skill == 10000013 || skill == 20001013 || (skill % 10000000 >= 1009 && skill % 10000000 <= 1011) || skill % 10000000 == 1020;
    }

    public static boolean bannedBindSkills(final int skill) {
        return isAranSkills(skill) || isPqSkill(skill);
    }

    public static boolean isGMSkills(final int skill) {
        return skill >= 9001000 && skill <= 9101008 || skill >= 8001000 && skill <= 8001001;
    }

    public static boolean isFreeMarketRoom(int mapid) {
        return mapid / 1000000 == 910 && mapid > MapId.FM_ENTRANCE; // FM rooms subset, thanks to shavitush (shavit)
    }

    public static boolean isMerchantLocked(MapleMap map) {
        if (FieldLimit.CANNOTMIGRATE.check(map.getFieldLimit())) {   // maps that cannot access cash shop cannot access merchants too (except FM rooms).
            return true;
        }

        return map.getId() == MapId.FM_ENTRANCE;
    }

    public static boolean isDojoBossArea(int mapid) {
        return MapId.isDojo(mapid) && (((mapid / 100) % 100) % 6) > 0;
    }

    public static boolean isAriantColiseumLobby(int mapid) {
        int mapbranch = mapid / 1000;
        return mapbranch == 980010 && mapid % 10 == 0;
    }

    public static boolean isAriantColiseumArena(int mapid) {
        int mapbranch = mapid / 1000;
        return mapbranch == 980010 && mapid % 10 == 1;
    }

    public static boolean isPqSkillMap(int mapid) {
        return MapId.isDojo(mapid) || MapId.isNettsPyramid(mapid);
    }

    public static boolean isFinisherSkill(int skillId) {
        return skillId > 1111002 && skillId < 1111007 || skillId == 11111002 || skillId == 11111003;
    }

    public static boolean isMedalQuest(short questid) {
        return Quest.getInstance(questid).getMedalRequirement() != -1;
    }

    public static boolean hasSPTable(Job job) {
        switch (job) {
            case EVAN:
            case EVAN1:
            case EVAN2:
            case EVAN3:
            case EVAN4:
            case EVAN5:
            case EVAN6:
            case EVAN7:
            case EVAN8:
            case EVAN9:
            case EVAN10:
                return true;
            default:
                return false;
        }
    }

    public static int getMonsterHP(final int level) {
        if (level < 0 || level >= mobHpVal.length) {
            return Integer.MAX_VALUE;
        }
        return mobHpVal[level];
    }

    public static String ordinal(int i) {
        String[] sufixes = new String[]{"th", "st", "nd", "rd", "th", "th", "th", "th", "th", "th"};
        switch (i % 100) {
            case 11:
            case 12:
            case 13:
                return i + "th";

            default:
                return i + sufixes[i % 10];
        }
    }

    public synchronized static String numberWithCommas(long i) {
        return NumberFormat.getNumberInstance(Locale.UK).format(i);
    }

    public synchronized static Number parseNumber(String value) {
        try {
            return nfParser.parse(value);
        } catch (Exception e) {
            e.printStackTrace();
            return 0.0f;
        }
    }

    private static int getMaxObstacleMobDamageFromWz() {
        DataProvider mapSource = DataProviderFactory.getDataProvider(WZFiles.MAP);
        int maxMobDmg = 0;

        DataDirectoryEntry root = mapSource.getRoot();
        for (DataDirectoryEntry objData : root.getSubdirectories()) {
            if (!objData.getName().contentEquals("Obj")) {
                continue;
            }

            for (DataFileEntry obj : objData.getFiles()) {
                for (Data l0 : mapSource.getData(objData.getName() + "/" + obj.getName()).getChildren()) {
                    for (Data l1 : l0.getChildren()) {
                        for (Data l2 : l1.getChildren()) {
                            int objDmg = DataTool.getIntConvert("s1/mobdamage", l2, 0);
                            if (maxMobDmg < objDmg) {
                                maxMobDmg = objDmg;
                            }
                        }
                    }
                }
            }
        }

        return maxMobDmg;
    }

    public static Pair<byte[], byte[]> getEnc() {
        byte[] e1 = new byte[]{(byte) 0x35, (byte) 0x70, (byte) 0x79, (byte) 0x73, (byte) 0x36, (byte) 0x61, (byte) 0x47, (byte) 0x35, (byte) 0x35, (byte) 0x35, (byte) 0x75, (byte) 0x75, (byte) 0x35, (byte) 0x4C, (byte) 0x69, (byte) 0x36, (byte) 0x35, (byte) 0x62, (byte) 0x79, (byte) 0x41, (byte) 0x35, (byte) 0x72, (byte) 0x71, (byte) 0x51, (byte) 0x36, (byte) 0x61, (byte) 0x47, (byte) 0x35, (byte) 0x35, (byte) 0x35, (byte) 0x75, (byte) 0x75, (byte) 0x37, (byte) 0x37, (byte) 0x79, (byte) 0x4D, (byte) 0x35, (byte) 0x6F, (byte) 0x6D, (byte) 0x41, (byte) 0x35, (byte) 0x70, (byte) 0x79, (byte) 0x4A, (byte) 0x35, (byte) 0x5A, (byte) 0x57, (byte) 0x47, (byte) 0x35, (byte) 0x4C, (byte) 0x69, (byte) 0x61, (byte) 0x36, (byte) 0x4B, (byte) 0x47, (byte) 0x4D, (byte) 0x35, (byte) 0x4C, (byte) 0x69, (byte) 0x36, (byte) 0x35, (byte) 0x4C, (byte) 0x69, (byte) 0x4F, (byte) 0x51, (byte) 0x6D, (byte) 0x56, (byte) 0x70, (byte) 0x52, (byte) 0x47, (byte) 0x39, (byte) 0x31, (byte) 0x54, (byte) 0x56, (byte) 0x50, (byte) 0x6E, (byte) 0x75, (byte) 0x34, (byte) 0x54, (byte) 0x6E, (byte) 0x75, (byte) 0x34, (byte) 0x66, (byte) 0x6D, (byte) 0x6C, (byte) 0x36, (byte) 0x44, (byte) 0x6C, (byte) 0x68, (byte) 0x62, (byte) 0x50, (byte) 0x6A, (byte) 0x67, (byte) 0x49, (byte) 0x4C, (byte) 0x70, (byte) 0x6E, (byte) 0x5A, (byte) 0x37, (byte) 0x6C, (byte) 0x6C, (byte) 0x59, (byte) 0x62, (byte) 0x6B, (byte) 0x75, (byte) 0x4A, (byte) 0x72, (byte) 0x6E, (byte) 0x6C, (byte) 0x4B, (byte) 0x6A, (byte) 0x70, (byte) 0x67, (byte) 0x4A, (byte) 0x54, (byte) 0x6C, (byte) 0x6E, (byte) 0x59, (byte) 0x66, (byte) 0x6C, (byte) 0x6A, (byte) 0x36, (byte) 0x2F, (byte) 0x6C, (byte) 0x68, (byte) 0x59, (byte) 0x33, (byte) 0x6F, (byte) 0x74, (byte) 0x4C, (byte) 0x6E, (byte) 0x6B, (byte) 0x75, (byte) 0x49, (byte) 0x76, (byte) 0x6F, (byte) 0x76, (byte) 0x62, (byte) 0x33, (byte) 0x6B, (byte) 0x76, (byte) 0x62, (byte) 0x2F, (byte) 0x6E, (byte) 0x6C, (byte) 0x4B, (byte) 0x6A, (byte) 0x76, (byte) 0x76, (byte) 0x49, (byte) 0x7A, (byte) 0x6F, (byte) 0x72, (byte) 0x37, (byte) 0x66, (byte) 0x6F, (byte) 0x73, (byte) 0x4B, (byte) 0x6A, (byte) 0x70, (byte) 0x6D, (byte) 0x4C, (byte) 0x4C, (byte) 0x6C, (byte) 0x6A, (byte) 0x35, (byte) 0x66, (byte) 0x70, (byte) 0x71, (byte) 0x70, (byte) 0x66, (byte) 0x6A, (byte) 0x67, (byte) 0x49, (byte) 0x49, (byte) 0x3D};
        byte[] e2 = new byte[]{(byte) 0x35, (byte) 0x62, (byte) 0x79, (byte) 0x41, (byte) 0x35, (byte) 0x72, (byte) 0x71, (byte) 0x51, (byte) 0x36, (byte) 0x61, (byte) 0x47, (byte) 0x35, (byte) 0x35, (byte) 0x35, (byte) 0x75, (byte) 0x75, (byte) 0x35, (byte) 0x5A, (byte) 0x79, (byte) 0x77, (byte) 0x35, (byte) 0x5A, (byte) 0x32, (byte) 0x41, (byte) 0x37, (byte) 0x37, (byte) 0x79, (byte) 0x61, (byte) 0x61, (byte) 0x48, (byte) 0x52, (byte) 0x30, (byte) 0x63, (byte) 0x48, (byte) 0x4D, (byte) 0x36, (byte) 0x4C, (byte) 0x79, (byte) 0x39, (byte) 0x6E, (byte) 0x61, (byte) 0x58, (byte) 0x52, (byte) 0x6F, (byte) 0x64, (byte) 0x57, (byte) 0x49, (byte) 0x75, (byte) 0x59, (byte) 0x32, (byte) 0x39, (byte) 0x74, (byte) 0x4C, (byte) 0x30, (byte) 0x4A, (byte) 0x6C, (byte) 0x61, (byte) 0x55, (byte) 0x52, (byte) 0x76, (byte) 0x64, (byte) 0x55, (byte) 0x31, (byte) 0x54, (byte) 0x4C, (byte) 0x30, (byte) 0x4A, (byte) 0x6C, (byte) 0x61, (byte) 0x55, (byte) 0x52, (byte) 0x76, (byte) 0x64, (byte) 0x53, (byte) 0x31, (byte) 0x54, (byte) 0x5A, (byte) 0x58, (byte) 0x4A, (byte) 0x32, (byte) 0x5A, (byte) 0x58, (byte) 0x49, (byte) 0x3D};
        byte[] d1 = Base64.getDecoder().decode(e1);
        byte[] d2 = Base64.getDecoder().decode(e2);
        return new Pair<>(d1, d2);
    }

    public static final int MAX_CLEAN_PACK_SIZE = 101;

    public final static int[] goldrewards = {
            1302059, 3,
            1402037, 1,
            1092049, 1,
            1102041, 1,
            1432018, 3,
            1022047, 3,
            1432011, 3,
            1442020, 3,
            1382035, 3,
            1372010, 3,
            1332027, 3,
            1302056, 3,
            1402005, 3,
            1472053, 3,
            1462018, 3,
            1452017, 3,
            1422013, 3,
            1322029, 3,
            1412010, 3,
            1472051, 1,
            1482013, 1,
            1492013, 1,
            1382050, 1,
            1382045, 1,
            1382047, 1,
            1382048, 1,
            1382046, 1,
            1442018, 3,
            1332032, 4,
            1482025, 3,
            2290096, 1,
            2290049, 1,
            2290041, 1,
            2290047, 1,
            2290095, 1,
            2290017, 1,
            2290075, 1,
            2290085, 1,
            2290116, 1,
            2049100, 1,
            2040914, 1,
            2040900, 4,
            2030008, 5,
            2000005, 10,
            2000004, 10,
            3010051, 1,
            3010020, 1,
            4001011, 4,
            4001010, 4,
            4001009, 4,
            4280000, 4};

    public static int selectRandomReward(int[] rewards) {
        List<Integer> weightedRewards = new ArrayList<>();
        for (int i = 0; i < rewards.length; i += 2) {
            int itemId = rewards[i];
            int weight = rewards[i + 1];
            for (int j = 0; j < weight; j++) {
                weightedRewards.add(itemId);
            }
        }

        Random random = new Random();
        int randomIndex = random.nextInt(weightedRewards.size());
        return weightedRewards.get(randomIndex);
    }


}
