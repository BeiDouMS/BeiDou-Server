package org.gms.server;

import org.gms.client.Client;
import org.gms.dao.mapper.GameLoginMapper;
import org.junit.jupiter.api.Test;

import java.sql.Date;

import static org.junit.jupiter.api.Assertions.*;

class CashTradeAuthTest {
    @Test
    void strictAccountBirthdayRequiresActiveSessionAndNonDefaultDate() {
        var row = new GameLoginMapper.Session();
        row.setState(Client.LOGIN_LOGGEDIN);
        assertFalse(CashTradeAuth.matches(null, 20000229));
        assertFalse(CashTradeAuth.matches(row, 20000229));
        row.setBirthday(Date.valueOf("2005-05-11"));
        assertFalse(CashTradeAuth.matches(row, 20050511));
        row.setBirthday(Date.valueOf("2001-03-01"));
        assertFalse(CashTradeAuth.matches(row, 20010229));
        assertFalse(CashTradeAuth.matches(row, 20010230));
        assertFalse(CashTradeAuth.matches(row, -1));
        row.setBirthday(Date.valueOf("2000-02-29"));
        assertTrue(CashTradeAuth.matches(row, 20000229));
        row.setState(Client.LOGIN_SERVER_TRANSITION);
        assertFalse(CashTradeAuth.matches(row, 20000229));
    }
}
