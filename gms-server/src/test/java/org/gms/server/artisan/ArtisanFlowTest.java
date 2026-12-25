package org.gms.server.artisan;

import com.alibaba.fastjson2.JSON;
import org.gms.client.Character;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.manager.ServerManager;
import org.gms.server.artisan.ArtisanLedger.Hunt;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

import java.time.Instant;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 用内存存储替换数据库边界，验证动作、保存、换目标、消耗和重登共用同一套业务代码。 */
class ArtisanFlowTest {
    static final class MemoryStore extends ArtisanStore {
        MemoryStore() { super(null,null); }
        String account, role;
        boolean fail;
        @Override public ArtisanPayouts.Receipt settle(ArtisanPayouts.Ticket t,int op,String reason) {
            var h=Hunt.valueOf(t.boss());
            var outcome=new ArtisanPayouts.Receipt[1];
            change(t.accountId(),t.characterId(),Instant.parse(t.createdAt()),book->{
                int before=book.miss(h);
                var got=book.clear(h,t::roll,t.locked());
                outcome[0]=new ArtisanPayouts.Receipt(got.name(),op,reason,before,book.miss(h));
            });
            return outcome[0];
        }
        @Override public ArtisanLedger load(int aid,int id,Instant time) {
            return ArtisanLedger.read(account,role,time);
        }
        @Override public ArtisanLedger change(int aid,int id,Instant time,Consumer<ArtisanLedger> change) {
            var state=load(aid,id,time);
            change.accept(state);
            if (fail) throw new IllegalStateException();
            account=state.account();
            role=state.role();
            return state;
        }
    }

    @Test void actualOperationsCarryThroughLogoutAndDoNotSpendTwice(@TempDir Path root) {
        var chr=mock(Character.class);
        var inv=mock(Inventory.class);
        var weapon=mock(Equip.class);
        var progress=new ArtisanProgress();
        when(chr.getArtisan()).thenReturn(progress);
        when(chr.getId()).thenReturn(21);
        when(chr.getAccountId()).thenReturn(11);
        when(chr.isAlive()).thenReturn(true);
        when(chr.isLoggedInWorld()).thenReturn(true);
        when(chr.getLevel()).thenReturn(160);
        when(chr.getInventory(InventoryType.EQUIPPED)).thenReturn(inv);
        when(inv.getItem((short)-11)).thenReturn(weapon);
        when(weapon.getPosition()).thenReturn((short)-11);
        when(weapon.getItemId()).thenReturn(1302169);
        var store=new MemoryStore();
        var context=mock(ApplicationContext.class);
        when(context.getBean(ArtisanStore.class)).thenReturn(store);
        when(context.getBean(ArtisanPayouts.class)).thenReturn(new ArtisanPayouts(store,root));
        try (var app=mockStatic(ServerManager.class)) {
            app.when(ServerManager::getApplicationContext).thenReturn(context);
            assertEquals("OK",ArtisanWorkshop.act(chr,1,-1));
            for (int i=0;i<60;i++) progress.kill(160,120);
            assertEquals("DUTY",ArtisanWorkshop.act(chr,2,-1));
            assertEquals("SHORT",ArtisanWorkshop.act(chr,2,-1));
            assertEquals(6,ArtisanWorkshop.view(chr)[9]);
            assertEquals("ATTUNED",ArtisanWorkshop.act(chr,4,0));
            assertEquals("CHANGED",ArtisanWorkshop.act(chr,4,0));
            assertEquals(2,ArtisanWorkshop.view(chr)[9]);
            assertEquals(1,progress.bonus(weapon).attack());

            assertEquals("OK",ArtisanWorkshop.act(chr,6,-1));
            assertTrue(ArtisanWorkshop.selected(chr,Hunt.H04));
            // 预置连续五次未中，从实际工坊入口走第六次保底。
            var now=Instant.now();
            var state=store.load(11,21,now);
            var values=JSON.parseObject(state.account(),int[].class);
            values[ArtisanLedger.OFFSET]=5;
            store.account=JSON.toJSONString(values);
            ArtisanWorkshop.clear(chr,Hunt.H04,now,true);
            String once=store.account;
            ArtisanWorkshop.clear(chr,Hunt.H04,now,true);
            assertEquals(once,store.account);
            assertEquals(1,ArtisanWorkshop.view(chr)[32]);
            store.fail=true;
            assertEquals("ERROR",ArtisanWorkshop.act(chr,11,-1));
            assertEquals(once,store.account);
            store.fail=false;
            assertEquals("LEARNED",ArtisanWorkshop.act(chr,11,-1));
            assertEquals("LIMIT",ArtisanWorkshop.act(chr,11,-1));
            assertEquals(0,ArtisanWorkshop.view(chr)[32]);

            var restored=new ArtisanProgress();
            when(chr.getArtisan()).thenReturn(restored);
            ArtisanWorkshop.restore(chr);
            assertEquals(1,restored.bonus(weapon).attack());
            var pendant=mock(Equip.class);
            when(pendant.getPosition()).thenReturn((short)-17);
            assertEquals(2,restored.bonus(pendant).all());
            verify(chr,times(2)).equipChanged();
        }
    }
}
