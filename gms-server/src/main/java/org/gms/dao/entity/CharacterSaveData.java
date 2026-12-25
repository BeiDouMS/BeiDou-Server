package org.gms.dao.entity;

import lombok.Getter;
import lombok.Setter;

import java.sql.Timestamp;

/** 角色主表写入快照。只传递标量，避免映射时重新读取可变游戏对象。 */
@Getter
@Setter
public class CharacterSaveData {
    private int id;
    private int accountId;
    private String name;
    private int world;
    private int level;
    private int fame;
    private int str;
    private int dex;
    private int luk;
    private int intelligence;
    private long exp;
    private long gachaExp;
    private int hp;
    private int mp;
    private int maxHp;
    private int maxMp;
    private String sp;
    private int ap;
    private int gm;
    private int skinColor;
    private int gender;
    private int job;
    private int hair;
    private int face;
    private int map;
    private long meso;
    private int hpMpUsed;
    private int spawnPoint;
    private int party;
    private int buddyCapacity;
    private int messengerId;
    private int messengerPosition;
    private int mountLevel;
    private int mountExp;
    private int mountTiredness;
    private int equipSlots;
    private int useSlots;
    private int setupSlots;
    private int etcSlots;
    private int monsterBookCover;
    private int vanquisherStage;
    private int dojoPoints;
    private int lastDojoStage;
    private int finishedDojoTutorial;
    private int vanquisherKills;
    private int matchCardWins;
    private int matchCardLosses;
    private int matchCardTies;
    private int omokWins;
    private int omokLosses;
    private int omokTies;
    private String dataString;
    private int fquest;
    private long jailExpire;
    private int partnerId;
    private int marriageItemId;
    private Timestamp lastExpGainTime;
    private int ariantPoints;
    private boolean partySearch;
    private long limitBreak;
}
