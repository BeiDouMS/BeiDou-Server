/*
 * This file is part of the OdinMS Maple Story Server
 * Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
 * Matthias Butz <matze@odinms.de>
 * Jan Christian Meyer <vimes@odinms.de>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation version 3 as published by
 * the Free Software Foundation. You may not use, modify or distribute
 * this program under any other version of the GNU Affero General Public
 * License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.gms.combat.element;

import org.gms.server.life.Element;

/**
 * 双端统一元素编码（0..6），与客户端 Mob.cpp 及 WZ 元素字母保持一致。
 * 与服务端旧 {@link Element}（NEUTRAL=0, PHYSICAL=1, FIRE=2, ...）枚举值不同，
 * 所有 0x374B~0x374F 元素协议与 DB 附魔字段一律使用本枚举。
 */
public enum ElementCode {
    NEUTRAL(0, 'P'),
    FIRE(1, 'F'),
    ICE(2, 'I'),
    LIGHTNING(3, 'L'),
    POISON(4, 'S'),
    HOLY(5, 'H'),
    DARKNESS(6, 'D');

    private static final ElementCode[] VALUES = values();

    private final byte code;
    private final char wzChar;

    ElementCode(int code, char wzChar) {
        this.code = (byte) code;
        this.wzChar = wzChar;
    }

    public byte getCode() {
        return code;
    }

    public char getWzChar() {
        return wzChar;
    }

    /** 元素对应位掩码：0=0，1..6=1 << (code - 1)，全 6 元素为 0x3F。 */
    public byte bitMask() {
        return code == 0 ? 0 : (byte) (1 << (code - 1));
    }

    public boolean isElemental() {
        return code != 0;
    }

    /** 按数字编码取枚举，越界返回 NEUTRAL（避免异常包导致攻击链路崩溃）。 */
    public static ElementCode fromCode(int code) {
        if (code < 0 || code >= VALUES.length) {
            return NEUTRAL;
        }
        return VALUES[code];
    }

    /** 按 WZ 字母取枚举（P/F/I/L/S/H/D），未知返回 NEUTRAL。 */
    public static ElementCode fromWzChar(char c) {
        for (ElementCode e : VALUES) {
            if (e.wzChar == Character.toUpperCase(c)) {
                return e;
            }
        }
        return NEUTRAL;
    }

    /** 由服务端旧 Element 枚举转换，PHYSICAL 与 NEUTRAL 均映射为 NEUTRAL(0)。 */
    public static ElementCode fromElement(Element element) {
        if (element == null) {
            return NEUTRAL;
        }
        return switch (element) {
            case FIRE -> FIRE;
            case ICE -> ICE;
            case LIGHTING -> LIGHTNING;
            case POISON -> POISON;
            case HOLY -> HOLY;
            case DARKNESS -> DARKNESS;
            case NEUTRAL, PHYSICAL -> NEUTRAL;
        };
    }

    /** 转回服务端旧 Element 枚举（NEUTRAL(0) 映射为 Element.NEUTRAL）。 */
    public Element toElement() {
        return switch (this) {
            case FIRE -> Element.FIRE;
            case ICE -> Element.ICE;
            case LIGHTNING -> Element.LIGHTING;
            case POISON -> Element.POISON;
            case HOLY -> Element.HOLY;
            case DARKNESS -> Element.DARKNESS;
            case NEUTRAL -> Element.NEUTRAL;
        };
    }
}
