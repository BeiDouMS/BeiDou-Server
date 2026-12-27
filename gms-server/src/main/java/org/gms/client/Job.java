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

import lombok.Getter;
import org.gms.util.I18nUtil;


public enum Job {
    BEGINNER(0, I18nUtil.getMessage("job.name.0")),
    WARRIOR(100, I18nUtil.getMessage("job.name.100")),
    FIGHTER(110, I18nUtil.getMessage("job.name.110")), CRUSADER(111, I18nUtil.getMessage("job.name.111")), HERO(112, I18nUtil.getMessage("job.name.112")),
    PAGE(120, I18nUtil.getMessage("job.name.120")), WHITEKNIGHT(121, I18nUtil.getMessage("job.name.121")), PALADIN(122,  I18nUtil.getMessage("job.name.122")),
    SPEARMAN(130,  I18nUtil.getMessage("job.name.130")), DRAGONKNIGHT(131,  I18nUtil.getMessage("job.name.131")), DARKKNIGHT(132, I18nUtil.getMessage("job.name.132")),

    MAGICIAN(200, I18nUtil.getMessage("job.name.200")),
    FP_WIZARD(210, I18nUtil.getMessage("job.name.210")), FP_MAGE(211, I18nUtil.getMessage("job.name.211")), FP_ARCHMAGE(212, I18nUtil.getMessage("job.name.212")),
    IL_WIZARD(220, I18nUtil.getMessage("job.name.220")), IL_MAGE(221, I18nUtil.getMessage("job.name.221")), IL_ARCHMAGE(222, I18nUtil.getMessage("job.name.222")),
    CLERIC(230, I18nUtil.getMessage("job.name.230")), PRIEST(231, I18nUtil.getMessage("job.name.231")), BISHOP(232, I18nUtil.getMessage("job.name.232")),

    BOWMAN(300, I18nUtil.getMessage("job.name.300")),
    PATHFINDER1(301, I18nUtil.getMessage("job.name.301")),
    PATHFINDER2(330, I18nUtil.getMessage("job.name.330")),
    PATHFINDER3(331, I18nUtil.getMessage("job.name.331")),
    PATHFINDER4(332, I18nUtil.getMessage("job.name.332")),
    HUNTER(310, I18nUtil.getMessage("job.name.310")), RANGER(311, I18nUtil.getMessage("job.name.311")), BOWMASTER(312, I18nUtil.getMessage("job.name.312")),
    CROSSBOWMAN(320, I18nUtil.getMessage("job.name.320")), SNIPER(321, I18nUtil.getMessage("job.name.321")), MARKSMAN(322, I18nUtil.getMessage("job.name.322")),

    THIEF(400, I18nUtil.getMessage("job.name.400")),
    ASSASSIN(410,I18nUtil.getMessage("job.name.410")), HERMIT(411, I18nUtil.getMessage("job.name.411")), NIGHTLORD(412, I18nUtil.getMessage("job.name.412")),
    BANDIT(420, I18nUtil.getMessage("job.name.420")), CHIEFBANDIT(421, I18nUtil.getMessage("job.name.421")), SHADOWER(422, I18nUtil.getMessage("job.name.422")),
    // 双刀（独立创角 job=4 → 教程新手 → NPC 转 430–434）
    BLADE_RECRUIT(430, I18nUtil.getMessage("job.name.430")), BLADE_ACOLYTE(431, I18nUtil.getMessage("job.name.431")),
    BLADE_SPECIALIST(432, I18nUtil.getMessage("job.name.432")), BLADE_LORD(433, I18nUtil.getMessage("job.name.433")),
    BLADE_MASTER(434, I18nUtil.getMessage("job.name.434")),

    PIRATE(500, I18nUtil.getMessage("job.name.500")),
    CANNONEER1(501, I18nUtil.getMessage("job.name.501")),
    CANNONEER2(530, I18nUtil.getMessage("job.name.530")),
    CANNONEER3(531, I18nUtil.getMessage("job.name.531")),
    CANNONEER4(532, I18nUtil.getMessage("job.name.532")),
    BRAWLER(510, I18nUtil.getMessage("job.name.510")), MARAUDER(511, I18nUtil.getMessage("job.name.511")), BUCCANEER(512, I18nUtil.getMessage("job.name.512")),
    GUNSLINGER(520, I18nUtil.getMessage("job.name.520")), OUTLAW(521, I18nUtil.getMessage("job.name.521")), CORSAIR(522, I18nUtil.getMessage("job.name.522")),

    MAPLELEAF_BRIGADIER(800, I18nUtil.getMessage("job.name.800")),
    GM(900, I18nUtil.getMessage("job.name.900")), SUPERGM(910, I18nUtil.getMessage("job.name.910")),

    NOBLESSE(1000, I18nUtil.getMessage("job.name.1000")),
    DAWNWARRIOR1(1100, I18nUtil.getMessage("job.name.1100")), DAWNWARRIOR2(1110, I18nUtil.getMessage("job.name.1110")), DAWNWARRIOR3(1111, I18nUtil.getMessage("job.name.1111")), DAWNWARRIOR4(1112, I18nUtil.getMessage("job.name.1112")),
    BLAZEWIZARD1(1200, I18nUtil.getMessage("job.name.1200")), BLAZEWIZARD2(1210, I18nUtil.getMessage("job.name.1210")), BLAZEWIZARD3(1211,I18nUtil.getMessage("job.name.1211")), BLAZEWIZARD4(1212,I18nUtil.getMessage("job.name.1212")),
    WINDARCHER1(1300,I18nUtil.getMessage("job.name.1300")), WINDARCHER2(1310, I18nUtil.getMessage("job.name.1310")), WINDARCHER3(1311, I18nUtil.getMessage("job.name.1311")), WINDARCHER4(1312, I18nUtil.getMessage("job.name.1312")),
    NIGHTWALKER1(1400,I18nUtil.getMessage("job.name.1400")), NIGHTWALKER2(1410,I18nUtil.getMessage("job.name.1410")), NIGHTWALKER3(1411,I18nUtil.getMessage("job.name.1411")), NIGHTWALKER4(1412,I18nUtil.getMessage("job.name.1412")),
    THUNDERBREAKER1(1500,I18nUtil.getMessage("job.name.1500")), THUNDERBREAKER2(1510,I18nUtil.getMessage("job.name.1510")), THUNDERBREAKER3(1511,I18nUtil.getMessage("job.name.1511")), THUNDERBREAKER4(1512,I18nUtil.getMessage("job.name.1512")),

    LEGEND(2000, I18nUtil.getMessage("job.name.2000")), EVAN(2001, I18nUtil.getMessage("job.name.2001")),
    ARAN1(2100, I18nUtil.getMessage("job.name.2100")), ARAN2(2110, I18nUtil.getMessage("job.name.2110")), ARAN3(2111, I18nUtil.getMessage("job.name.2111")), ARAN4(2112, I18nUtil.getMessage("job.name.2112")),

    EVAN1(2200,I18nUtil.getMessage("job.name.2200")), EVAN2(2210, I18nUtil.getMessage("job.name.2210")), EVAN3(2211, I18nUtil.getMessage("job.name.2211")), EVAN4(2212, I18nUtil.getMessage("job.name.2212")), EVAN5(2213, I18nUtil.getMessage("job.name.2213")), EVAN6(2214, I18nUtil.getMessage("job.name.2214")),
    EVAN7(2215, I18nUtil.getMessage("job.name.2215")), EVAN8(2216, I18nUtil.getMessage("job.name.2216")), EVAN9(2217, I18nUtil.getMessage("job.name.2217")), EVAN10(2218, I18nUtil.getMessage("job.name.2218")),

    // ---- 192 创角职业（JobType.type → s9 内部 jobId，取自 197 JobType.java）----
    // 注意：Job.getById() 对未知 id 静默回落 BEGINNER，故新职业 id 必须真实登记，
    // 否则重登后职业丢失。出生规格/白名单见 creator.JobType。
    RESISTANCE_LEGIONNAIRE(3000, I18nUtil.getMessage("job.name.3000")),
    // 旧枚举名仅用于 192 创建分组 5。2002 是精灵新手，不是骑士团风灵使者。
    WIND_ARCHER_BEGINNER(2002, I18nUtil.getMessage("job.name.2002")),
    MERCEDES1(2300, I18nUtil.getMessage("job.name.2300")),
    MERCEDES2(2310, I18nUtil.getMessage("job.name.2310")),
    MERCEDES3(2311, I18nUtil.getMessage("job.name.2311")),
    MERCEDES4(2312, I18nUtil.getMessage("job.name.2312")),
    DEMON_SLAYER(3001, I18nUtil.getMessage("job.name.3001")),
    PHANTOM(2003, I18nUtil.getMessage("job.name.2003")),
    MIHILE(5000, I18nUtil.getMessage("job.name.5000")),
    LUMINOUS(2004, I18nUtil.getMessage("job.name.2004")),
    KAISER(6000, I18nUtil.getMessage("job.name.6000")),
    ANGELIC_BUSTER(6001, I18nUtil.getMessage("job.name.6001")),
    XENON(3002, I18nUtil.getMessage("job.name.3002")),
    ZERO(10112, I18nUtil.getMessage("job.name.10112")),
    SHADE(2005, I18nUtil.getMessage("job.name.2005")),
    PINK_BEAN(13100, I18nUtil.getMessage("job.name.13100")),
    KINESIS(14000, I18nUtil.getMessage("job.name.14000")),
    CADENA(6002, I18nUtil.getMessage("job.name.6002")),
    ILLIUM(15000, I18nUtil.getMessage("job.name.15000")),
    ARK(15001, I18nUtil.getMessage("job.name.15001")),
    HOYOUNG(16000, I18nUtil.getMessage("job.name.16000")),
    ADELE(15002, I18nUtil.getMessage("job.name.15002")),
    KAIN(6003, I18nUtil.getMessage("job.name.6003")),
    YETI(13500, I18nUtil.getMessage("job.name.13500")),
    LARA(16001, I18nUtil.getMessage("job.name.16001")),
    MOXUAN(17000, I18nUtil.getMessage("job.name.17000")),
    HAYATO(4001, I18nUtil.getMessage("job.name.4001")),
    KANNA(4002, I18nUtil.getMessage("job.name.4002")),
    CHASE(11212, I18nUtil.getMessage("job.name.11212"));

    @Getter
    private final int id;
    @Getter
    private final String name;

    final static int maxId = 23;    // 2312 / 100

    Job(int id, String name) {
        this.id = id;
        this.name = name;
    }


    public static int getMax() {
        return maxId;
    }

    public static Job getById(int id) {
        for (Job l : Job.values()) {
            if (l.getId() == id) {
                return l;
            }
        }
        return BEGINNER;
    }

    public static Job getBy5ByteEncoding(int encoded) {
        return switch (encoded) {
            case 2 -> WARRIOR;
            case 4 -> MAGICIAN;
            case 8 -> BOWMAN;
            case 16 -> THIEF;
            case 32 -> PIRATE;
            case 1024 -> NOBLESSE;
            case 2048 -> DAWNWARRIOR1;
            case 4096 -> BLAZEWIZARD1;
            case 8192 -> WINDARCHER1;
            case 16384 -> NIGHTWALKER1;
            case 32768 -> THUNDERBREAKER1;
            default -> BEGINNER;
        };
    }

    public boolean isA(Job basejob) {  // thanks Steve (kaito1410) for pointing out an improvement here
        // 501 与 500 共用海盗装备，拳手和火枪手并不属于 501 一转。
        if (basejob == WIND_ARCHER_BEGINNER) return this == WIND_ARCHER_BEGINNER || isMercedes(id);
        if (this == WIND_ARCHER_BEGINNER) return false;
        if (isMercedes(basejob.id)) return isMercedes(id) && id >= basejob.id;
        if (basejob == BOWMAN && isMercedes(id)) return true;
        if (isPathfinder(basejob.id)) {
            return isPathfinder(id) && id >= basejob.id;
        }
        if (isCannoneer(basejob.id)) {
            return isCannoneer(id) && id >= basejob.id;
        }
        int basebranch = basejob.getId() / 10;
        return (getId() / 10 == basebranch && getId() >= basejob.getId()) || (basebranch % 10 == 0 && getId() / 100 == basejob.getId() / 100);
    }

    public static boolean isMercedes(int id) {
        return id == 2300 || (id >= 2310 && id <= 2312);
    }

    public static boolean isPathfinder(int id) {
        return id == 301 || (id >= 330 && id <= 332);
    }

    public static boolean isCannoneer(int id) {
        return id == 501 || (id >= 530 && id <= 532);
    }

    public int getJobNiche() {
        return (id / 100) % 10;
        
        /*
        case 0: BEGINNER;
        case 1: WARRIOR;
        case 2: MAGICIAN;
        case 3: BOWMAN;  
        case 4: THIEF;
        case 5: PIRATE;
        */
    }

    public static Job getJobStyleInternal(int jobid, byte opt) {
        int jobtype = jobid / 100;

        if (jobtype == WARRIOR.getId() / 100 || jobtype == DAWNWARRIOR1.getId() / 100 || jobtype == ARAN1.getId() / 100) {
            return WARRIOR;
        } else if (jobtype == MAGICIAN.getId() / 100 || jobtype == BLAZEWIZARD1.getId() / 100 || jobtype == EVAN1.getId() / 100) {
            return MAGICIAN;
        } else if (jobtype == BOWMAN.getId() / 100 || jobtype == WINDARCHER1.getId() / 100 || isMercedes(jobid)) {
            if (jobid / 10 == CROSSBOWMAN.getId() / 10) {
                return CROSSBOWMAN;
            } else {
                return BOWMAN;
            }
        } else if (jobtype == THIEF.getId() / 100 || jobtype == NIGHTWALKER1.getId() / 100) {
            return THIEF;
        } else if (jobtype == PIRATE.getId() / 100 || jobtype == THUNDERBREAKER1.getId() / 100) {
            if (isCannoneer(jobid) || opt == (byte) 0x80) {
                return BRAWLER;
            } else {
                return GUNSLINGER;
            }
        }

        return BEGINNER;
    }
}
