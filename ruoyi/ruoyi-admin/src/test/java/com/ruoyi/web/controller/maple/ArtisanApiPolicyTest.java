package com.ruoyi.web.controller.maple;

import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArtisanApiPolicyTest
{
    @Test
    void onlyTheQuestMenuMayForwardExplicitMethods()
    {
        String path = "/management/v1/artisan/";
        Set<String> quests = Set.of("maple:quests:open","maple:quests:artisan","maple:quests:retry");
        Set<String> players = Set.of("maple:players:open");
        for (String op : Set.of("rules", "snapshot", "audit", "simulate"))
        {
            assertTrue(GameApiPolicy.allowed(quests, "GET", path + op));
            assertFalse(GameApiPolicy.allowed(players, "GET", path + op));
            assertFalse(GameApiPolicy.allowed(quests, "POST", path + op));
        }
        assertTrue(GameApiPolicy.allowed(quests, "POST", path + "retry"));
        assertFalse(GameApiPolicy.allowed(players, "POST", path + "retry"));
        assertFalse(GameApiPolicy.allowed(quests, "GET", path + "retry"));
        assertFalse(GameApiPolicy.allowed(quests, "POST", path + "retry/"));
        assertFalse(GameApiPolicy.allowed(Set.of("*:*:*"), "POST", path + "grant"));
    }
}
