package org.gms.client;

import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.GameLoginMapper;
import org.gms.support.OfflineGameContext;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class CharacterListFailureTest {
    @Test void queryFailureDoesNotLookLikeAnEmptyAccount() throws Exception {
        var client = mock(Client.class);
        when(client.loadCharacters(0)).thenCallRealMethod();
        try (var db = mockStatic(DatabaseConnection.class)) {
            db.when(DatabaseConnection::getConnection).thenThrow(new SQLException());
            assertArrayEquals(PacketCreator.getLoginFailed(6).getBytes(), PacketCreator.getCharList(client, 0, 0).getBytes());
        }
    }

    @Test void incompleteListFailsAsAWholeAndCanBeLoadedAgain() throws Exception {
        var client = mock(Client.class);
        when(client.loadCharacters(0)).thenCallRealMethod();
        var connection = mock(Connection.class);
        var first = mock(Character.class);
        var second = mock(Character.class);
        var rows = List.of(new GameLoginMapper.CharacterRow(10, "a"), new GameLoginMapper.CharacterRow(11, "b"));
        try (var db = mockStatic(DatabaseConnection.class);
             var mapper = mockStatic(BorrowedMapper.class);
             var characters = mockStatic(Character.class)) {
            db.when(DatabaseConnection::getConnection).thenReturn(connection);
            mapper.when(() -> BorrowedMapper.call(eq(connection), eq(GameLoginMapper.class), any()))
                    .thenReturn(rows, rows, List.of());
            characters.when(() -> Character.loadCharFromDB(10, client, false)).thenReturn(first);
            characters.when(() -> Character.loadCharFromDB(11, client, false)).thenReturn(null, second);
            assertArrayEquals(PacketCreator.getLoginFailed(6).getBytes(), PacketCreator.getCharList(client, 0, 0).getBytes());
            assertEquals(List.of(first, second), client.loadCharacters(0).orElseThrow());
            assertTrue(client.loadCharacters(0).orElseThrow().isEmpty());
        }
    }
}
