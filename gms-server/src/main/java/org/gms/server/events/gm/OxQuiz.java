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
package org.gms.server.events.gm;

import org.gms.client.Character;
import org.gms.provider.Data;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.DataTool;
import org.gms.provider.wz.WZFiles;
import org.gms.server.maps.MapleMap;
import org.gms.util.I18nUtil;
import org.gms.util.PacketCreator;
import org.gms.util.Randomizer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The resource determines the available sets and questions. Never advance into a missing question. */
public final class OxQuiz {
    record Question(int set, int number, int answer, String prompt, String explanation) {}
    private final MapleMap map;
    private final Event round;
    private final List<Question> questions;
    private int cursor;

    public OxQuiz(MapleMap map) {
        this(map, chooseSet(DataProviderFactory.getDataProvider(WZFiles.ETC).getData("OXQuiz.img")));
    }

    OxQuiz(MapleMap map, List<Question> questions) {
        this.map = map;
        this.round = map.getChannelServer().getEvent();
        this.questions = questions;
    }

    static List<Question> chooseSet(Data quiz) {
        List<List<Question>> groups = new ArrayList<>();
        if (quiz != null) for (Data group : quiz.getChildren()) {
            if (!group.getName().matches("[0-9]{1,3}")) continue;
            int set = Integer.parseInt(group.getName());
            if (set > 255) continue;
            List<Question> questions = new ArrayList<>();
            for (Data data : group.getChildren()) {
                if (!data.getName().matches("[0-9]{1,4}")) continue;
                int answer = DataTool.getInt("a", data, -1);
                String prompt = text(data, "q");
                if (!prompt.isBlank() && (answer == 0 || answer == 1)) {
                    questions.add(new Question(set, Integer.parseInt(data.getName()), answer, prompt, text(data, "d")));
                }
            }
            questions.sort(Comparator.comparingInt(Question::number));
            if (!questions.isEmpty()) groups.add(questions);
        }
        if (groups.isEmpty()) throw new IllegalStateException("No OX questions available");
        return groups.get(Randomizer.nextInt(groups.size()));
    }

    private static String text(Data data, String key) {
        Data child = data.getChildByPath(key);
        if (child == null || !(child.getData() instanceof String value)) return "";
        return value.replaceAll("[\\p{Cntrl}]+", " ").strip();
    }

    private boolean correct(Character p, int answer) {
        var position = p.getPosition();
        return position.y > -26 && (answer == 0 && position.x > -234 || answer == 1 && position.x < -234);
    }

    public void sendQuestion() {
        if (round == null || round.phase() != Event.Phase.PLAYING || map.getOx() != this) return;
        Question current = questions.get(cursor);
        map.broadcastMessage(PacketCreator.showOXQuiz(current.set(), current.number(), true));
        map.broadcastMessage(PacketCreator.serverNotice(6,
                I18nUtil.getMessage("ChannelEvent.question", current.prompt())));
        round.later(30000, () -> judge(current));
    }

    private void judge(Question question) {
        if (map.getOx() != this || cursor >= questions.size() || questions.get(cursor) != question) return;
        cursor++;
        map.broadcastMessage(PacketCreator.showOXQuiz(question.set(), question.number(), false));
        String result = I18nUtil.getMessage(question.answer() == 0 ? "ChannelEvent.right" : "ChannelEvent.left",
                question.explanation());
        map.broadcastMessage(PacketCreator.serverNotice(6, result));
        List<Character> survivors = new ArrayList<>();
        for (Character p : round.players()) {
            if (!round.competing(p) || p.getMap() != map) continue;
            if (correct(p, question.answer())) {
                ChannelEvents.tell(p, "correct");
                p.gainExp(200, true, true);
                survivors.add(p);
            } else {
                ChannelEvents.disqualify(p, round);
            }
        }
        if (survivors.size() <= 2 || cursor == questions.size()) {
            for (Character p : survivors) if (round.competing(p)) round.qualify(p);
            ChannelEvents.finish(map.getChannelServer(), round);
        } else round.later(3000, this::sendQuestion);
    }
}
