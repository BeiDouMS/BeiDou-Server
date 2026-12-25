package org.gms.server.artisan;

import com.alibaba.fastjson2.JSON;
import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.gms.client.inventory.Equip;
import org.junit.jupiter.api.Test;

import javax.script.ScriptContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.function.IntSupplier;

import static org.gms.server.artisan.ArtisanCraft.*;
import static org.gms.server.artisan.ArtisanCraft.Outcome.*;
import static org.gms.server.artisan.ArtisanCraft.Recipe.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

public class ArtisanCraftTest {
    static final Instant MONDAY=Instant.parse("2026-01-04T20:00:00Z");
    private static Outcome make(ArtisanLedger s,Recipe r) {
        return s.craft().make(s,r,s.craft().bag[REV],-1,true,()->99);
    }

    @Test void firstDayHasACompletePathAndExtraDataIsSeparate() {
        var s=ArtisanLedger.read(null,null,MONDAY);
        assertEquals(ArtisanLedger.Result.DUTY,s.fieldDuty());
        assertEquals(2,s.craft().bag[GATHER]);
        for (var r:new Recipe[]{MINE,PICK,STAR_ORE,STAR_ORE,ALCHEMY,PENDANT,RED,DRINK_HP})
            assertEquals(OK,make(s,r),r.name());
        assertEquals(SHORT,make(s,PICK));
        assertEquals(LIMIT,make(s,PENDANT));
        assertEquals(9,s.craft().bag[HP]);
        assertEquals(130,s.craft().bag[XP]);
        assertEquals(180,s.get(ArtisanLedger.ENERGY));
        assertEquals(16,s.get(ArtisanLedger.CREDIT));
        var reload=ArtisanLedger.read(s.account(),s.role(),MONDAY.plus(1,ChronoUnit.DAYS));
        reload.restoreCraft(s.craft().account(),s.craft().role());
        assertEquals(480,reload.get(ArtisanLedger.ENERGY));
        assertEquals(1,reload.craft().personal[APPRENTICE]);
        assertEquals(9,reload.craft().bag[HP]);
        assertEquals(CHANGED,reload.craft().make(reload,DRINK_HP,0,-1,true,()->fail()));
        assertEquals(9,reload.craft().bag[HP]);
        var alt=ArtisanLedger.read(s.account(),null,MONDAY);
        alt.restoreCraft(s.craft().account(),null);
        assertEquals(0,alt.craft().personal[APPRENTICE]);
        assertThrows(IllegalStateException.class,()->alt.restoreCraft("[]",null));
        assertThrows(IllegalStateException.class,()->alt.restoreCraft(null,"[1,2,0,0,0]"));
    }

    @Test void guaranteedTenthStarCostsExactlyTheWorstCaseAndNeverRollsAtLimit() {
        var empty=ArtisanLedger.read(null,null,MONDAY);
        var data=JSON.parseObject(empty.account(),int[].class);
        data[ArtisanLedger.STAR]=100;
        data[ArtisanLedger.CREDIT]=5000;
        var s=ArtisanLedger.read(JSON.toJSONString(data),null,MONDAY);
        int[] tries={1,2,2,3,3,4,4,5,6,7};
        int[] stones={1,1,1,1,2,2,2,3,3,4};
        int[] fees={5,10,15,20,30,40,55,70,90,120};
        int spent=0,cost=0;
        for(int star=0;star<10;star++) {
            for(int count=1;count<=tries[star];count++) {
                IntSupplier rng=count==tries[star]?()->fail("guarantee"):()->99;
                assertEquals(count==tries[star]?OK:MISS,s.craft().make(s,STAR_UP,s.craft().bag[REV],-1,true,rng));
                spent+=stones[star];
                cost+=fees[star];
            }
            assertEquals(star+1,s.craft().personal[STAR_LEVEL]);
            assertEquals(0,s.craft().personal[MISSES]);
        }
        assertEquals(100-spent,s.get(ArtisanLedger.STAR));
        assertEquals(5000-cost,s.get(ArtisanLedger.CREDIT));
        assertEquals(LIMIT,make(s,STAR_UP));
        assertEquals(SHORT,make(s,SOCKET_UP));
    }

    @Test void pendantAndSixRingsCountOnlyOnceAndDoNotUseCashPositions() {
        var s=ArtisanLedger.read(null,"[6,0,1]",MONDAY);
        s.restoreCraft(null,"[10,0,16,1,1]");
        var progress=new ArtisanProgress();
        progress.load(s);
        var eq=mock(Equip.class);
        var pass=new ArtisanProgress.Worn();
        for (int pos:new int[]{-51,-17,-12,-13,-15,-16,-52,-53,-151,-117}) {
            when(eq.getPosition()).thenReturn((short)pos);
            assertEquals(pos==-51||pos==-12 ? 3:0,progress.bonus(eq,pass).all());
        }
        when(eq.getPosition()).thenReturn((short)-17);
        assertEquals(3,progress.bonus(eq,new ArtisanProgress.Worn()).all());
        when(eq.getPosition()).thenReturn((short)-11);
        when(eq.getItemId()).thenReturn(1372005);
        assertEquals(new ArtisanProgress.Bonus(48,160,0,26),progress.bonus(eq));
    }

    @Test void graalShowsCurrentPricesAndRequiresARealConfirmation() throws Exception {
        var d=new ArtisanWorkshopTest.Dialogue();
        var values=new int[34];
        values[17]=9;
        values[18]=9;
        values[19]=6;
        values[23]=18;
        values[24]=7;
        values[25]=4;
        values[26]=120;
        try (var ws=mockStatic(ArtisanWorkshop.class); var js=GraalJSScriptEngine.create()) {
            ws.when(()->ArtisanWorkshop.productionView(d.player)).thenReturn(values);
            ws.when(()->ArtisanWorkshop.produce(d.player,"STAR_UP",9,-1)).thenReturn("OK");
            var context=js.getBindings(ScriptContext.ENGINE_SCOPE);
            context.put("polyglot.js.allowHostAccess",true);
            context.put("polyglot.js.allowHostClassLookup",true);
            context.put("cm",d);
            js.eval(Files.readString(Path.of("scripts-zh-CN/npc/ArtisanStreet.js")));
            js.eval("start();action(1,4,100)");
            assertTrue(d.line.contains("100%") && d.line.contains("120"));
            js.eval("action(0,1,0);start();action(1,4,100);action(1,1,0);action(1,1,0)");
            ws.verify(()->ArtisanWorkshop.produce(d.player,"STAR_UP",9,-1),times(1));
            assertTrue(d.line.contains("成功"));
        }
    }
}
