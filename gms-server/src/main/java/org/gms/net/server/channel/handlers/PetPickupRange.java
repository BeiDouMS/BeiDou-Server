package org.gms.net.server.channel.handlers;

import java.awt.Point;
import org.gms.client.Character;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.PetPickupRules.Rule;
import org.gms.server.maps.Foothold;
import org.gms.server.maps.FootholdTree;

/** 距离用宠物脚点与掉落原始落点。地面连通性取自地图，不用客户端传入的落点或平台编号。 */
final class PetPickupRange {
    private PetPickupRange() {}

    static int radius(Character owner, Rule rule) {
        if (rule.premium()) return rule.radius();
        var equipment = owner.getInventory(InventoryType.EQUIPPED);
        int reach = equipment.getItem((short) -127) != null ? 200
                : equipment.getItem((short) -126) != null ? 100 : 30;
        return rule.reach(reach);
    }

    static boolean contains(Point pet, Point drop, int radius, int maxDy) {
        if (pet == null || drop == null) return false;
        long dx = (long) drop.x - pet.x;
        long dy = (long) drop.y - pet.y;
        return Math.abs(dx) <= radius && Math.abs(dy) <= maxDy && dx * dx + dy * dy <= (long) radius * radius;
    }

    private static int height(Foothold fh, int x) {
        return fh.getY1() + (int) (((long) fh.getY2() - fh.getY1()) * (x - fh.getX1())
                / (fh.getX2() - fh.getX1()));
    }

    static boolean sameFloor(FootholdTree tree, Point pet, Point drop, int maxDy) {
        if (tree == null) return Math.abs(pet.y - drop.y) <= 3;
        var ground = tree.findBelow(new Point(drop.x, drop.y - 2));
        var start = tree.findBelow(new Point(pet.x, pet.y - 2));
        if (ground == null || ground.isWall() || Math.abs(height(ground, drop.x) - drop.y) > 3) return false;
        // 绳梯、游泳或悬空时没有可沿用的脚下平台。脚下无近地面时只允许贴近掉落的同高度拾取。
        if (start == null || start.isWall() || height(start, pet.x) - pet.y > maxDy) {
            return Math.abs(pet.y - drop.y) <= 3;
        }

        // 允许斜坡和相连的短平台，禁止对着两层之间的小高度差跨层捡取。
        boolean right = drop.x >= pet.x;
        while (start.getId() != ground.getId()) {
            int edgeX = right ? start.getX2() : start.getX1();
            int edgeY = right ? start.getY2() : start.getY1();
            // 同一端点可以被 findBelow 分配到左右任一段，按端点的实际高度确认连接。
            if (edgeX == drop.x) {
                int entryX = right ? ground.getX1() : ground.getX2();
                int entryY = right ? ground.getY1() : ground.getY2();
                return entryX == edgeX && Math.abs(entryY - edgeY) <= 1;
            }
            if (right ? edgeX > drop.x : edgeX < drop.x) return false;
            int x = edgeX + (right ? 1 : -1);
            var next = tree.findBelow(new Point(x, edgeY - 3));
            if (next == null || next.isWall()) return false;
            int entryX = right ? next.getX1() : next.getX2();
            int entryY = right ? next.getY1() : next.getY2();
            if (entryX != edgeX || Math.abs(entryY - edgeY) > 1) return false;
            start = next;
        }
        return true;
    }
}
