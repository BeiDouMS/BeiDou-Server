/*
    This file is part of the HeavenMS MapleStory Server
    Copyleft (L) 2016 - 2019 RonanLana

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
package org.gms.net.server.coordinator.partysearch;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.config.GameConfig;
import org.gms.constants.id.MapId;
import org.gms.net.server.coordinator.world.InviteCoordinator;
import org.gms.net.server.world.Party;
import org.gms.provider.Data;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.DataTool;
import org.gms.provider.wz.WZFiles;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * @author Ronan
 */
public class PartySearchCoordinator {

    private final Map<Job, PartySearchStorage> storage = new HashMap<>();
    private final Map<Job, PartySearchEchelon> upcomers = new HashMap<>();

    private final List<Character> leaderQueue = new LinkedList<>();
    private final Lock leaderQueueRLock;
    private final Lock leaderQueueWLock;

    private final Map<Integer, Character> searchLeaders = new HashMap<>();
    private final Map<Integer, LeaderSearchMetadata> searchSettings = new ConcurrentHashMap<>();

    private final Map<Character, LeaderSearchMetadata> timeoutLeaders = new HashMap<>();

    private int updateCount = 0;

    private static final Map<Integer, Set<Integer>> mapNeighbors = fetchNeighbouringMaps();
    private static final Map<Integer, Job> jobTable = instantiateJobTable();

    public PartySearchCoordinator() {
        for (Job job : jobTable.values()) {
            storage.put(job, new PartySearchStorage());
            upcomers.put(job, new PartySearchEchelon());
        }

        ReadWriteLock leaderQueueLock = new ReentrantReadWriteLock(true);
        this.leaderQueueRLock = leaderQueueLock.readLock();
        this.leaderQueueWLock = leaderQueueLock.writeLock();
    }

    private static Map<Integer, Set<Integer>> fetchNeighbouringMaps() {
        Map<Integer, Set<Integer>> mapLinks = new HashMap<>();

        Data data = DataProviderFactory.getDataProvider(WZFiles.ETC).getData("MapNeighbors.img");
        if (data != null) {
            for (Data mapdata : data.getChildren()) {
                int mapid = Integer.parseInt(mapdata.getName());

                Set<Integer> neighborMaps = new HashSet<>();
                mapLinks.put(mapid, neighborMaps);

                for (Data neighbordata : mapdata.getChildren()) {
                    int neighborid = DataTool.getInt(neighbordata, MapId.NONE);

                    if (neighborid != MapId.NONE) {
                        neighborMaps.add(neighborid);
                    }
                }
            }
        }

        return mapLinks;
    }

    public static boolean isInVicinity(int callerMapid, int calleeMapid) {
        if (callerMapid == calleeMapid) {
            return true;
        }
        Set<Integer> vicinityMapids = mapNeighbors.get(callerMapid);
        if (vicinityMapids != null) {
            return vicinityMapids.contains(calleeMapid);
        }
        // Special areas (9xx) use the narrower map prefix on both sides.
        int divisor = callerMapid >= 900_000_000 ? 1_000_000 : 10_000_000;
        return callerMapid / divisor == calleeMapid / divisor;
    }

    private static Map<Integer, Job> instantiateJobTable() {
        Map<Integer, Job> table = new HashMap<>();

        List<Pair<Integer, Integer>> jobSearchTypes = new LinkedList<Pair<Integer, Integer>>() {{
            add(new Pair<>(Job.MAPLELEAF_BRIGADIER.getId(), 0));
            add(new Pair<>(0, 0));
            add(new Pair<>(Job.ARAN1.getId(), 0));
            add(new Pair<>(100, 3));
            add(new Pair<>(Job.DAWNWARRIOR1.getId(), 0));
            add(new Pair<>(200, 3));
            add(new Pair<>(Job.BLAZEWIZARD1.getId(), 0));
            add(new Pair<>(500, 2));
            add(new Pair<>(Job.THUNDERBREAKER1.getId(), 0));
            add(new Pair<>(400, 2));
            add(new Pair<>(Job.NIGHTWALKER1.getId(), 0));
            add(new Pair<>(300, 2));
            add(new Pair<>(Job.WINDARCHER1.getId(), 0));
            add(new Pair<>(Job.EVAN1.getId(), 0));
        }};

        int i = 0;
        for (Pair<Integer, Integer> p : jobSearchTypes) {
            table.put(i, Job.getById(p.getLeft()));
            i++;

            for (int j = 1; j <= p.getRight(); j++) {
                table.put(i, Job.getById(p.getLeft() + 10 * j));
                i++;
            }
        }

        return table;
    }

    private class LeaderSearchMetadata {
        private final int minLevel;
        private final int maxLevel;
        private final List<Job> searchedJobs;
        private final int targetSize;
        private final int partyId;

        private boolean canInvite(Character leader) {
            Party party = leader.getParty();
            return party != null && party.getId() == partyId && party.getLeaderId() == leader.getId()
                    && party.getMembers().size() < targetSize;
        }

        private int reentryCount;

        private List<Job> decodeSearchedJobs(int jobsSelected) {
            List<Job> searchedJobs = new LinkedList<>();

            int topByte = (int) ((Math.log(jobsSelected) / Math.log(2)) + 1e-5);

            for (int i = 0; i <= topByte; i++) {
                if (jobsSelected % 2 == 1) {
                    Job job = jobTable.get(i);
                    if (job != null) {
                        searchedJobs.add(job);
                    }
                }

                jobsSelected = jobsSelected >> 1;
                if (jobsSelected == 0) {
                    break;
                }
            }

            return searchedJobs;
        }

        private LeaderSearchMetadata(int minLevel, int maxLevel, int jobs, int targetSize, int partyId) {
            this.targetSize = targetSize;
            this.partyId = partyId;
            this.minLevel = minLevel;
            this.maxLevel = maxLevel;
            this.searchedJobs = decodeSearchedJobs(jobs);
            this.reentryCount = 0;
        }

    }

    public void attachPlayer(Character chr) {
        upcomers.get(getPartySearchJob(chr.getJob())).attachPlayer(chr);
    }

    public void detachPlayer(Character chr) {
        Job psJob = getPartySearchJob(chr.getJob());

        if (!upcomers.get(psJob).detachPlayer(chr)) {
            storage.get(psJob).detachPlayer(chr);
        }
    }

    public void updatePartySearchStorage() {
        for (Entry<Job, PartySearchEchelon> psUpdate : upcomers.entrySet()) {
            storage.get(psUpdate.getKey()).updateStorage(psUpdate.getValue().exportEchelon());
        }
    }

    private static Job getPartySearchJob(Job job) {
        if (job == null || job.getJobNiche() == 0) {
            return Job.BEGINNER;
        } else if (job.getId() >= Job.BLADE_RECRUIT.getId() && job.getId() <= Job.BLADE_MASTER.getId()) {
            // 083 组队检索只有飞侠、刺客、侠客三个选项。双刀归入飞侠，保留其余职业位序。
            return Job.THIEF;
        } else if (Job.isCannoneer(job.getId())) {
            // 原版 26 位检索中，火炮手共用海盗 bit 13，不能把 530 当作独立的检索分组。
            return Job.PIRATE;
        } else if (job.getId() >= 600 && job.getId() < 1000) {
            return Job.MAPLELEAF_BRIGADIER;
        }

        // 转职、上下线和检索共用此映射，只返回实际建有候选队列的职业。
        int step = job.getId() < 600 ? 10 : 100;
        int groupId = job.getId() / step * step;
        Job group = Job.getById(groupId);
        if (group.getId() == groupId && jobTable.containsValue(group)) return group;
        Job family = Job.getById(job.getJobNiche() * 100);
        return jobTable.containsValue(family) ? family : Job.BEGINNER;
    }

    private Character fetchPlayer(int callerCid, int callerMapid, Job job, int minLevel, int maxLevel) {
        return storage.get(getPartySearchJob(job)).callPlayer(callerCid, callerMapid, minLevel, maxLevel);
    }

    private void addQueueLeader(Character leader) {
        leaderQueueRLock.lock();
        try {
            leaderQueue.add(leader);
        } finally {
            leaderQueueRLock.unlock();
        }
    }

    private void removeQueueLeader(Character leader) {
        leaderQueueRLock.lock();
        try {
            leaderQueue.remove(leader);
        } finally {
            leaderQueueRLock.unlock();
        }
    }

    public void registerPartyLeader(Character leader, int minLevel, int maxLevel, int jobs, int targetSize) {
        if (searchLeaders.containsKey(leader.getId())) {
            return;
        }

        searchSettings.put(leader.getId(), new LeaderSearchMetadata(minLevel, maxLevel, jobs, targetSize, leader.getPartyId()));
        searchLeaders.put(leader.getId(), leader);
        addQueueLeader(leader);
    }

    private void registerPartyLeader(Character leader, LeaderSearchMetadata settings) {
        if (searchLeaders.containsKey(leader.getId())) {
            return;
        }

        searchSettings.put(leader.getId(), settings);
        searchLeaders.put(leader.getId(), leader);
        addQueueLeader(leader);
    }

    public void unregisterPartyLeader(Character leader) {
        Character toRemove = searchLeaders.remove(leader.getId());
        if (toRemove != null) {
            removeQueueLeader(toRemove);
            searchSettings.remove(leader.getId());
        } else {
            unregisterLongTermPartyLeader(leader);
        }
    }

    private Character searchPlayer(Character leader) {
        LeaderSearchMetadata settings = searchSettings.get(leader.getId());
        if (settings != null) {
            int minLevel = settings.minLevel, maxLevel = settings.maxLevel;
            Collections.shuffle(settings.searchedJobs);

            int leaderCid = leader.getId();
            int leaderMapid = leader.getMapId();
            for (Job searchJob : settings.searchedJobs) {
                Character chr = fetchPlayer(leaderCid, leaderMapid, searchJob, minLevel, maxLevel);
                if (chr != null) {
                    return chr;
                }
            }
        }

        return null;
    }

    // The settings instance identifies this search. Restarting with the same
    // size must not revive a previous invitation.
    public boolean canAcceptSearchInvite(Character leader, Party party, Object request) {
        if (leader == null || party == null || !(request instanceof LeaderSearchMetadata settings)) {
            return false;
        }
        return searchSettings.get(leader.getId()) == settings && leader.getParty() == party
                && settings.canInvite(leader);
    }

    private boolean sendPartyInviteFromSearch(Character chr, Character leader) {
        if (chr == null) {
            return false;
        }

        LeaderSearchMetadata settings = searchSettings.get(leader.getId());
        if (settings == null || !settings.canInvite(leader)) {
            chr.updatePartySearchAvailability(chr.getParty() == null);
            return false;
        }

        int leaderId = leader.getId();
        if (InviteCoordinator.createPartySearchInvite(leader, settings.partyId, chr.getId(), settings,
                () -> restoreTimedOutCandidate(chr, leaderId))) {
            chr.getDisabledPartySearchInvites().add(leaderId);
            chr.sendPacket(PacketCreator.partySearchInvite(leader));
            return true;
        }
        // An ordinary invite can still win putIfAbsent after the candidate was claimed.
        // A competing search invitation owns its own timeout and rejection handling.
        if (chr.isLoggedInWorld() && chr.getParty() == null
                && !InviteCoordinator.hasPartySearchInvite(chr.getId())) {
            chr.updatePartySearchAvailability(true);
        }
        return false;
    }

    private static void restoreTimedOutCandidate(Character candidate, int leaderId) {
        if (!candidate.isLoggedInWorld() || candidate.getParty() != null
                || InviteCoordinator.hasPartySearchInvite(candidate.getId())) {
            return;
        }
        candidate.getDisabledPartySearchInvites().remove(leaderId);
        // Character also checks the player's current recruitment preference.
        candidate.updatePartySearchAvailability(true);
    }

    private Pair<List<Character>, List<Character>> fetchQueuedLeaders() {
        List<Character> queuedLeaders, nextLeaders;

        leaderQueueWLock.lock();
        try {
            int splitIdx = Math.min(leaderQueue.size(), 100);

            queuedLeaders = new LinkedList<>(leaderQueue.subList(0, splitIdx));
            nextLeaders = new LinkedList<>(leaderQueue.subList(splitIdx, leaderQueue.size()));
        } finally {
            leaderQueueWLock.unlock();
        }

        return new Pair<>(queuedLeaders, nextLeaders);
    }

    private void registerLongTermPartyLeaders(List<Pair<Character, LeaderSearchMetadata>> recycledLeaders) {
        leaderQueueRLock.lock();
        try {
            for (Pair<Character, LeaderSearchMetadata> p : recycledLeaders) {
                timeoutLeaders.put(p.getLeft(), p.getRight());
            }
        } finally {
            leaderQueueRLock.unlock();
        }
    }

    private void unregisterLongTermPartyLeader(Character leader) {
        leaderQueueRLock.lock();
        try {
            timeoutLeaders.remove(leader);
        } finally {
            leaderQueueRLock.unlock();
        }
    }

    private void reinstateLongTermPartyLeaders() {
        Map<Character, LeaderSearchMetadata> timeoutLeadersCopy;
        leaderQueueWLock.lock();
        try {
            timeoutLeadersCopy = new HashMap<>(timeoutLeaders);
            timeoutLeaders.clear();
        } finally {
            leaderQueueWLock.unlock();
        }

        for (Entry<Character, LeaderSearchMetadata> e : timeoutLeadersCopy.entrySet()) {
            registerPartyLeader(e.getKey(), e.getValue());
        }
    }

    public void runPartySearch() {
        Pair<List<Character>, List<Character>> queuedLeaders = fetchQueuedLeaders();

        List<Character> searchedLeaders = new LinkedList<>();
        List<Character> recalledLeaders = new LinkedList<>();
        List<Character> expiredLeaders = new LinkedList<>();

        for (Character leader : queuedLeaders.getLeft()) {
            LeaderSearchMetadata current = searchSettings.get(leader.getId());
            if (current == null) {
                continue;
            }
            if (!current.canInvite(leader)) {
                searchSettings.remove(leader.getId(), current);
                searchLeaders.remove(leader.getId(), leader);
                continue;
            }
            Character chr = searchPlayer(leader);
            if (sendPartyInviteFromSearch(chr, leader)) {
                searchedLeaders.add(leader);
            } else {
                LeaderSearchMetadata settings = searchSettings.get(leader.getId());
                if (settings != null) {
                    if (settings.reentryCount < GameConfig.getServerInt("party_search_reentry_limit")) {
                        settings.reentryCount += 1;
                        recalledLeaders.add(leader);
                    } else {
                        expiredLeaders.add(leader);
                    }
                }
            }
        }

        leaderQueueRLock.lock();
        try {
            leaderQueue.clear();
            leaderQueue.addAll(queuedLeaders.getRight());

            try {
                leaderQueue.addAll(25, recalledLeaders);
            } catch (IndexOutOfBoundsException e) {
                leaderQueue.addAll(recalledLeaders);
            }
        } finally {
            leaderQueueRLock.unlock();
        }

        for (Character leader : searchedLeaders) {
            LeaderSearchMetadata active = searchSettings.get(leader.getId());
            if (active == null) {
                continue;
            }
            if (active.canInvite(leader)) {
                addQueueLeader(leader);
            } else {
                if (leader.isLoggedInWorld()) {
                    leader.dropMessage(5, "Your party search has ended.");
                }
                searchLeaders.remove(leader.getId());
                searchSettings.remove(leader.getId());
            }
        }

        List<Pair<Character, LeaderSearchMetadata>> recycledLeaders = new LinkedList<>();
        for (Character leader : expiredLeaders) {
            searchLeaders.remove(leader.getId());
            LeaderSearchMetadata settings = searchSettings.remove(leader.getId());

            if (leader.isLoggedInWorld()) {
                if (settings != null) {
                    recycledLeaders.add(new Pair<>(leader, settings));
                    if (GameConfig.getServerBoolean("use_debug") && leader.isGM()) {
                        leader.dropMessage(5, "Your Party Search token session is now on waiting queue for up to 7 minutes, to get it working right away please stop your Party Search and retry again later.");
                    }
                } else {
                    leader.dropMessage(5, "Your Party Search token session expired, please stop your Party Search and retry again later.");
                }
            }
        }

        if (!recycledLeaders.isEmpty()) {
            registerLongTermPartyLeaders(recycledLeaders);
        }

        updateCount++;
        if (updateCount % 77 == 0) {
            reinstateLongTermPartyLeaders();
        }
    }

}
