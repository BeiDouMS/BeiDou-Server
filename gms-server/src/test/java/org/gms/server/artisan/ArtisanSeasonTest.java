package org.gms.server.artisan;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.gms.server.artisan.ArtisanLedger.*;
import static org.gms.server.artisan.ArtisanLedger.Hunt.*;
import static org.gms.server.artisan.ArtisanLedger.Result.*;
import static org.junit.jupiter.api.Assertions.*;

/** 从空存档走正式账本。假定已满足穿戴与等级要求，不赠初始材料，不调整日历限额。 */
class ArtisanSeasonTest {
    private static final Instant MONDAY = Instant.parse("2026-01-04T20:00:00Z");
    private static final Hunt[] ROOT = {H11,H12,H13,H14};

    @Test
    void fiveDayExpeditionsReachAllFiveMarksEvenWithWorstRolls() {
        simulate(5, true, new int[]{1,2,2,3,4,8}, new int[]{1,1,1,2,4,6,10,15,22,32,46});
    }

    @Test
    void threeDaySoloNeverNeedsAGroupOrBlueprintForTheLastWeapon() {
        simulate(3, false, new int[]{2,3,4,5,7,13}, new int[]{1,1,2,4,6,10,16,25,36,53,77});
    }

    private static void simulate(int days, boolean party, int[] expectedD, int[] expectedW) {
        var book = read(null,null,MONDAY);
        int[] crafted = new int[6];
        int[] advanced = new int[11];
        int last = expectedW[10];
        for (int week=1; week<=last; week++) {
            for (int day=0; day<days; day++) {
                Instant date = MONDAY.plus((week-1)*7L + day, ChronoUnit.DAYS);
                book = read(book.account(),book.role(),date);
                assertEquals(DUTY, book.fieldDuty());
                assertEquals(DUTY, book.fieldDuty());
                if (day==0) {
                    if (party) {
                        // 先做满当日勤务，再追货。每周只打一位四王，轮换到各自第八次。
                        for (Hunt hunt : new Hunt[]{H04,ROOT[(week-1)%4]}) {
                            assertEquals(OK, book.select(hunt));
                            var result = book.clear(hunt, () -> 99, true);
                            assertTrue(result==MATERIAL || result==PAPER);
                            if (result==PAPER && !book.learned(hunt)) assertEquals(LEARNED,book.learn(hunt));
                        }
                        assertEquals(week>=32,book.marks()==31);
                    } else {
                        // 两份各需额外 60 杀的后勤合同，与普通勤务分开计。
                        assertEquals(OK,book.supply());
                        assertEquals(OK,book.supply());
                    }
                    assertEquals(LIMIT,book.supply());
                }
                while (book.tier()<6 && book.forge(book.tier(),true)==FORGED)
                    crafted[book.tier()-1]=week;
                while (book.step()<11 && book.advance(book.step(),200,true)==ATTUNED)
                    advanced[book.step()-1]=week;
            }
            assertEquals(days,book.get(BOXES));
            assertEquals(days*2,book.get(WEEKLY));
        }
        assertArrayEquals(expectedD,crafted);
        assertArrayEquals(expectedW,advanced);
        assertEquals(party ? 31 : 0,book.marks());
        assertEquals(days*8*last-1840,book.get(UPGRADE));
        assertEquals(days*8*last-280,book.get(TICKETS));
        assertEquals(days*110*last-4000,book.get(LEAVES));
        assertEquals((party ? 4 : 2)*last-42,book.get(SEAL));
    }
}
