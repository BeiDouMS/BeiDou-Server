package org.gms.server.artisan;

import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.gms.client.Character;
import org.gms.client.inventory.Equip;
import org.gms.net.packet.OutPacket;
import org.gms.server.artisan.ArtisanLedger.Hunt;
import org.gms.server.artisan.ArtisanLedger.Result;
import org.junit.jupiter.api.Test;

import javax.script.ScriptContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

public class ArtisanWorkshopTest {
    private static final Instant NOW=Instant.parse("2026-12-25T04:00:00Z");

    @Test void logisticsUnlocksSoloProgressWithoutPayingAThirdContract() {
        var state=ArtisanLedger.read(null,null,NOW);
        assertEquals(Result.OK,state.supply());
        assertEquals(Result.OK,state.supply());
        assertEquals(Result.LIMIT,state.supply());
        state.select(Hunt.H04);
        assertEquals(Result.PAPER,state.clear(Hunt.H04,()->0));
        assertEquals(2,state.get(ArtisanLedger.SEAL));
        assertEquals(2,state.contracts());
        var next=ArtisanLedger.read(state.account(),state.role(),NOW.plusSeconds(7*86400));
        assertEquals(0,next.contracts());
        assertEquals(1,next.papers(Hunt.H04));
    }

    @Test void lateTargetDoesNotSpendFamilyOrResetPity() {
        var state=ArtisanLedger.read(null,null,NOW);
        state.select(Hunt.H12);
        assertEquals(Result.DUTY, state.clear(Hunt.H12,()->fail("late roll"),false));
        assertTrue(state.chosen(Hunt.H12));
        assertFalse(state.locked(Hunt.H12));
        var chr=mock(Character.class);
        when(chr.getId()).thenReturn(55);
        var run=new ArtisanRun("PIERREBattle");
        try(var workshop=mockStatic(ArtisanWorkshop.class)) {
            workshop.when(ArtisanWorkshop::enabled).thenReturn(true);
            workshop.when(()->ArtisanWorkshop.selected(chr,Hunt.H12)).thenReturn(false,true);
            run.capture(chr);
            run.enter(55);
            run.exit(55);
            run.capture(chr);
            assertFalse(run.lockedFor(55));
            workshop.verify(()->ArtisanWorkshop.selected(chr,Hunt.H12),times(1));
        }
    }

    @Test void switchedEquipmentRecomputesButNeverEditsTheTradingItem() {
        var state=ArtisanLedger.read(null,"[6,11,31]",NOW);
        var progress=new ArtisanProgress();
        progress.load(state);
        var eq=mock(Equip.class);
        when(eq.getPosition()).thenReturn((short)-11);
        when(eq.getItemId()).thenReturn(1432086);
        var expected=new ArtisanProgress.Bonus(18,160,16,0);
        assertEquals(expected,progress.bonus(eq));
        assertEquals(expected,progress.bonus(eq));
        when(eq.getItemId()).thenReturn(1382035);
        assertEquals(new ArtisanProgress.Bonus(18,160,0,23),progress.bonus(eq));
        when(eq.getPosition()).thenReturn((short)-10);
        assertEquals(new ArtisanProgress.Bonus(0,0,0,0),progress.bonus(eq));
        when(eq.getPosition()).thenReturn((short)-5);
        when(eq.getItemId()).thenReturn(1050000);
        assertEquals(4,progress.bonus(eq).all());
        when(eq.getItemId()).thenReturn(1040000);
        assertEquals(2,progress.bonus(eq).all());
    }

    @Test void packetCarriesOnlyTheSummedSlotBonusInNegotiatedOrder() {
        var out=mock(OutPacket.class);
        new ArtisanProgress.Bonus(18,160,16,0).plus(new ArtisanProgress.Bonus(2,0,0,0)).writeTo(out);
        var seq=inOrder(out);
        seq.verify(out).writeByte(0x41);
        seq.verify(out).writeByte(1);
        seq.verify(out).writeShort(20);
        seq.verify(out).writeShort(160);
        seq.verify(out).writeShort(16);
        seq.verify(out).writeShort(0);
        seq.verifyNoMoreInteractions();
    }

    public static class Dialogue {
        final Character player=mock(Character.class);
        String line;
        int closed;
        public Character getPlayer() { return player; }
        public int getNpc() { return 9031012; }
        public void sendSimple(String text) { line=text; }
        public void sendOk(String text) { line=text; }
        public void sendYesNo(String text) { line=text; }
        public void dispose() { closed++; }
    }

    @Test void realNpcScriptOnGraalRejectsCancellationAndDoubleClicks() throws Exception {
        var cm=new Dialogue();
        var snapshot=new int[60];
        snapshot[13]=-1;
        try(var mock=mockStatic(ArtisanWorkshop.class);
            var engine=GraalJSScriptEngine.create()) {
            mock.when(()->ArtisanWorkshop.view(cm.player)).thenReturn(snapshot);
            mock.when(()->ArtisanWorkshop.act(cm.player,10,-1)).thenReturn("OK");
            var bindings=engine.getBindings(ScriptContext.ENGINE_SCOPE);
            bindings.put("polyglot.js.allowHostAccess",true);
            bindings.put("polyglot.js.allowHostClassLookup",true);
            bindings.put("cm",cm);
            engine.eval(Files.readString(Path.of("scripts-zh-CN/npc/9031000.js")));
            engine.eval("start();action(1,4,3);action(0,1,0)");
            assertEquals(1,cm.closed);
            mock.verify(()->ArtisanWorkshop.act(any(),anyInt(),anyInt()),never());
            engine.eval("start();action(1,4,20);action(1,4,34)");
            assertTrue(cm.line.contains("法弗纳"));
            engine.eval("action(1,4,10);action(1,1,0);action(1,1,0)");
            mock.verify(()->ArtisanWorkshop.act(cm.player,10,-1),times(1));
            assertEquals(2,cm.closed);
            assertTrue(cm.line.contains("已登记"));
        }
    }
}
