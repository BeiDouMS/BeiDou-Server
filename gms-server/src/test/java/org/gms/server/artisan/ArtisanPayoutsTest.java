package org.gms.server.artisan;

import org.gms.dao.entity.CharactersDO;
import org.gms.dao.mapper.CharactersMapper;
import org.gms.dao.mapper.ArtisanValueMapper;
import org.gms.server.artisan.ArtisanLedger.Hunt;
import org.gms.server.artisan.ArtisanPayouts.Ticket;
import org.gms.server.artisan.ArtisanPayouts.Receipt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArtisanPayoutsTest {
    static final Instant NOW=Instant.parse("2026-01-11T19:59:59Z");
    @TempDir Path root;

    @Test void pendingSurvivesProcessAndRetryIsBoundToReceiptAndOriginalRoll() {
        var db=new ArtisanFlowTest.MemoryStore();
        var state=db.load(11,21,NOW);
        state.select(Hunt.H04);
        db.account=state.account();
        var service=new ArtisanPayouts(db,root);
        var ticket=service.prepare(11,21,Hunt.H04,NOW,true);
        db.fail=true;
        assertThrows(IllegalStateException.class,()->service.deliver(ticket));
        var restarted=new ArtisanPayouts(db,root);
        assertEquals("PENDING",restarted.audit(11,21,50).getFirst().get("status"));
        assertTrue(restarted.audit(11,22,50).isEmpty());
        assertThrows(IllegalArgumentException.class,()->restarted.retry("../bad",10,"retry"));
        assertThrows(IllegalArgumentException.class,()->restarted.retry(ticket.settlementId(),0,"retry"));
        assertThrows(IllegalArgumentException.class,()->restarted.retry(ticket.settlementId(),10," "));
        db.fail=false;
        var done=restarted.retry(ticket.settlementId(),10,"checked | replay");
        assertEquals(ticket,done.ticket());
        assertEquals(ticket.roll()<12?"PAPER":"MATERIAL",done.receipt().result());
        assertEquals(done.receipt(),Receipt.decode(done.receipt().encode()));
        var after=db.account;
        assertThrows(IllegalStateException.class,()->restarted.retry(ticket.settlementId(),10,"duplicated"));
        restarted.recover(11);
        assertEquals(after,db.account);
        assertEquals(1,db.load(11,21,NOW.plusSeconds(20)).material(Hunt.H04));
        assertEquals(10,restarted.audit(11,21,50).getFirst().get("operatorId"));
    }

    @Test void crossDayReplaysOnlyInOrderAndDamagedFileDoesNotBlockOthers() throws Exception {
        var db=new ArtisanFlowTest.MemoryStore();
        var payouts=new ArtisanPayouts(db,root);
        var first=payouts.prepare(11,21,Hunt.H04,NOW,false);
        var second=payouts.prepare(11,21,Hunt.H04,NOW.plusSeconds(2),false);
        Files.writeString(root.resolve("11/pending/defect.json"),"{");
        assertEquals(2,payouts.audit(11,21,50).size());
        assertTrue(Files.exists(root.resolve("11/pending/defect.json")));
        assertThrows(IllegalStateException.class,()->payouts.retry(second.settlementId(),7,"out of order"));
        assertNull(db.account);
        payouts.recover(11);
        assertEquals(2,payouts.audit(11,21,50).size());
        assertEquals(4,db.load(11,21,NOW.plusSeconds(2)).get(ArtisanLedger.UPGRADE));
        assertEquals(ArtisanLedger.Result.DUTY,payouts.deliver(first));
        try (var files=Files.list(root.resolve("11/blocked"))) { assertEquals(1,files.count()); }
    }

    @Test void retryFollowsAccountQueueEvenWhenFilteringAnotherCharacter() throws Exception {
        var payouts=new ArtisanPayouts(new ArtisanFlowTest.MemoryStore(),root);
        var first=payouts.prepare(11,21,Hunt.H04,NOW,false);
        var later=payouts.prepare(11,22,Hunt.H04,NOW.plusSeconds(2),false);
        assertEquals(true,payouts.audit(11,21,1).getFirst().get("retryable"));
        assertEquals(false,payouts.audit(11,22,1).getFirst().get("retryable"));
        assertThrows(IllegalStateException.class,()->payouts.retry(later.settlementId(),7,"skip"));
        var path=root.resolve("11/pending/"+first.settlementId()+".json");
        byte[] stale=Files.readAllBytes(path);
        payouts.retry(first.settlementId(),7,"first");
        Files.write(path,stale);
        assertEquals(false,payouts.audit(11,21,1).getFirst().get("retryable"));
        assertEquals(true,payouts.audit(11,22,1).getFirst().get("retryable"));
        payouts.retry(later.settlementId(),7,"second");
        assertFalse(Files.exists(path));
        assertEquals("SETTLED",payouts.audit(11,22,1).getFirst().get("status"));
    }

    @Test void deletedRoleIsQuarantinedInsteadOfBlockingTheAccount() {
        var db=mock(ArtisanStore.class);
        var payouts=new ArtisanPayouts(db,root);
        var deleted=payouts.prepare(11,21,Hunt.H04,NOW,false);
        var valid=payouts.prepare(11,22,Hunt.H04,NOW.plusSeconds(2),false);
        when(db.settle(deleted,0,"")).thenThrow(new ArtisanStore.InvalidTicket());
        when(db.settle(valid,0,"")).thenReturn(new Receipt("DUTY",0,"",0,0));
        assertEquals(ArtisanLedger.Result.DUTY,payouts.deliver(valid));
        payouts.recover(11);
        verify(db,times(1)).settle(deleted,0,"");
    }

    @Test void committedReceiptWinsIfProcessDiesBeforeArchiving() throws Exception {

        var players=mock(CharactersMapper.class);
        when(players.selectOneById(21)).thenReturn(CharactersDO.builder().id(21).accountid(11).build());
        Map<String,String> rows=new HashMap<>();
        var db=new ArtisanStore(players,new ArtisanValueMapper() {
            public String get(String id,String type,String name) { return rows.get(id+"-"+type+"-"+name); }
            public int save(String id,String type,String name,String value) {
                rows.put(id+"-"+type+"-"+name,value);
                return 1;
            }
            public int receipt(String id,String type,String name,String value) {
                assertNull(get(id,type,name));
                return save(id,type,name,value);
            }
        });
        {
            db.change(11,21,NOW,b->b.select(Hunt.H04));
            var service=new ArtisanPayouts(db,root);
            Ticket ticket=service.prepare(11,21,Hunt.H04,NOW,true);
            Receipt committed=db.settle(ticket,0,"");
            var copy=Map.copyOf(rows);
            var damaged=root.resolve("11/history/"+ticket.settlementId()+".json");
            Files.createDirectories(damaged.getParent());
            Files.writeString(damaged,"{");
            assertEquals(true,service.audit(11,21,1).getFirst().get("retryable"));
            assertEquals("{",Files.readString(damaged));
            new ArtisanPayouts(db,root).recover(11);
            assertEquals(copy,rows);
            assertEquals(committed.result(),service.audit(11,21,1).getFirst().get("result"));
            assertEquals(1,db.load(11,21,NOW).material(Hunt.H04));
            assertThrows(ArtisanStore.InvalidTicket.class,()->
                    db.settle(service.prepare(11,99,Hunt.H04,NOW,true),1,"wrong owner"));
        }
    }

    @Test void webSimulationMatchesBothFreeRoutesAndDoesNotWrite() {
        var db=mock(ArtisanStore.class);
        var players=mock(CharactersMapper.class);
        var api=new ArtisanAdminService(players,db,new ArtisanPayouts(db,root));
        assertEquals(46,((int[])api.simulate(5,true).get("weeksW"))[10]);
        assertEquals(77,((int[])api.simulate(3,false).get("weeksW"))[10]);
        assertThrows(IllegalArgumentException.class,()->api.simulate(0,true));
        assertThrows(IllegalArgumentException.class,()->api.snapshot(77));
        verifyNoInteractions(db);
    }
}
