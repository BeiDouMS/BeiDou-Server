package org.gms.server.maps;

import org.gms.provider.Data;
import org.gms.provider.DataTool;
import org.gms.provider.wz.XMLWZFile;

import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/** Offline portal inventory. Edge direction, scripts, door IDs and destination names must survive export. */
public final class FieldRouteSurvey {
    private FieldRouteSurvey() {}

    private static String text(Data node, String key) {
        Data value = node.getChildByPath(key);
        if (value == null || value.getData() == null) return "";
        return value.getData().toString().replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
    }

    private static int number(Data node, String key, int missing) {
        return DataTool.getInt(key, node, missing);
    }

    private static void write(PrintWriter stream, Object... columns) {
        for (int i = 0; i < columns.length; i++) {
            if (i > 0) stream.print('\t');
            stream.print(columns[i]);
        }
        stream.println();
    }

    public static void main(String[] args) throws Exception {
        var source = new XMLWZFile(Path.of(args[0]));
        var ids = FieldDataResolver.mapIds(source.getRoot());
        int failed = 0;
        try (var fields = new PrintWriter(args[1], StandardCharsets.UTF_8);
             var doors = new PrintWriter(args[2], StandardCharsets.UTF_8)) {
            write(fields, "id", "status", "town", "returnMap", "forcedReturn", "entry", "first", "limit", "fieldType", "timed", "level", "footholds");
            write(doors, "map", "slot", "pn", "pt", "tm", "tn", "script", "x", "y", "once");
            for (int id : ids) {
                try {
                    var field = FieldDataResolver.resolve(id, source::getData);
                    Data info = field.info();
                    int solid = 0;
                    for (Data layer : FieldDataResolver.children(field.scene(), "foothold")) {
                        for (Data group : layer) {
                            for (Data line : group) {
                                if (number(line, "x1", 0) != number(line, "x2", 0)) solid++;
                            }
                        }
                    }
                    int door = 128;
                    for (Data p : FieldDataResolver.children(field.scene(), "portal")) {
                        int type = number(p, "pt", -1);
                        write(doors, id, type == Portal.DOOR_PORTAL ? door++ : Integer.parseInt(p.getName()),
                                text(p, "pn"), type, number(p, "tm", 999999999), text(p, "tn"), text(p, "script"),
                                number(p, "x", 0), number(p, "y", 0), text(p, "onlyOnce"));
                    }
                    write(fields, id, "OK", number(info, "town", 0), number(info, "returnMap", 999999999),
                            number(info, "forcedReturn", 999999999), text(info, "onUserEnter"), text(info, "onFirstUserEnter"),
                            text(info, "fieldLimit"), text(info, "fieldType"), text(info, "timeLimit"), text(info, "lvLimit"), solid);
                } catch (RuntimeException e) {
                    write(fields, id, e.getClass().getSimpleName());
                    failed++;
                }
            }
            if (fields.checkError() || doors.checkError()) throw new java.io.IOException("Incomplete field survey");
        }
        System.out.printf("scanned=%d rejected=%d%n", ids.size(), failed);
    }
}
