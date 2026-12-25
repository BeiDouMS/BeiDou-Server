package org.gms.controller;

import org.gms.client.Client;
import org.gms.client.command.Command;
import org.gms.client.command.CommandsExecutor;
import org.gms.config.I18nConfig;
import org.gms.dao.entity.CommandInfoDO;
import org.gms.dao.mapper.CommandInfoMapper;
import org.gms.exception.BizException;
import org.gms.management.AccessService;
import org.gms.management.AdminPermissions;
import org.gms.manager.ServerManager;
import org.gms.property.ServiceProperty;
import org.gms.service.CommandService;
import org.gms.service.CommandService.Edit;
import org.gms.service.UserDetailsImpl;
import org.gms.util.I18nUtil;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.context.MessageSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

public class AdminCommandTest {
    private static final String BODY = """
            {"requestId":"12345678-1234-4123-8123-123456789abc","data":{"id":9,"syntax":"probe",
             "clazz":"Probe","defaultLevel":2,"expectedLevel":2,"expectedEnabled":true,"level":4,"enabled":true}}
            """;
    private final CommandInfoMapper mapper = mock(CommandInfoMapper.class);
    private final PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    private CommandService service;

    public static class Probe extends Command {
        public Probe() { setDescription("probe help"); }
        @Override public void execute(Client client, String[] params) { fail("Editing cannot execute a command"); }
    }

    @BeforeAll static void messages() {
        // 独立测试只初始化原消息源，不启动游戏或连接业务库。
        var ctx = mock(ApplicationContext.class);
        var settings = new ServiceProperty();
        settings.setLanguage("zh-CN");
        var config = new I18nConfig();
        when(ctx.getBean(ServiceProperty.class)).thenReturn(settings);
        when(ctx.getBean("messageSource", MessageSource.class)).thenReturn(config.messageSource());
        when(ctx.getBean("logSource", MessageSource.class)).thenReturn(config.logSource());
        when(ctx.getBean("exceptionSource", MessageSource.class)).thenReturn(config.exceptionSource());
        try (var manager = mockStatic(ServerManager.class)) {
            manager.when(ServerManager::getApplicationContext).thenReturn(ctx);
            I18nUtil.getExceptionMessage("adminweb.denied");
        }
    }

    @BeforeEach void setup() {
        // 只提供两个无副作用的测试实现。真实聊天处理、地图和玩家实例都不参与。
        var executor = mock(CommandsExecutor.class);
        when(executor.definitions()).thenReturn(Map.of("probe", new CommandsExecutor.Definition(2, Probe.class),
                "builtin", new CommandsExecutor.Definition(0, Probe.class)));
        try (var executors = mockStatic(CommandsExecutor.class)) {
            executors.when(CommandsExecutor::getInstance).thenReturn(executor);
            service = new CommandService(mapper, tx);
        }
        when(tx.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        when(mapper.lockCommand(9)).thenReturn(row(2, true));
        when(mapper.countBySyntax("probe")).thenReturn(1);
        when(mapper.updateSettings(9, 4, true, 2, true)).thenReturn(1);
    }

    private static CommandInfoDO row(int level, boolean enabled) {
        return CommandInfoDO.builder().id(9).syntax("probe").clazz("Probe").defaultLevel(2)
                .level(level).enabled(enabled).build();
    }

    private static Edit change(int level, boolean enabled) {
        return new Edit(9, "probe", "Probe", 2, 2, true, level, enabled);
    }

    @Test void acceptsOnlyTheTypedSettingsEnvelope() {
        assertEquals(change(4, true), CommandController.parse(BODY.getBytes(StandardCharsets.UTF_8)).getData());
        for (String bad : List.of(BODY.replace("\"level\":4", "\"level\":0.5"),
                BODY.replace("\"enabled\":true", "\"enabled\":1"),
                BODY.replace("\"id\":9", "\"id\":9,\"id\":2"),
                BODY.replace("\"id\":9", "\"id\":9,\"params\":[\"unknown\"]"),
                BODY.replace("12345678-", "invalid-"), BODY + "{}")) {
            assertThrows(BizException.class, () -> CommandController.parse(bad.getBytes(StandardCharsets.UTF_8)));
        }
    }

    @Test void checksTheLiveRootGrantEvenWhenOtherEditRightsArePresent() {
        var access = mock(AccessService.class);
        var controller = new CommandController(service, access);
        var actor = new UserDetailsImpl(7, "staff", "", List.of());
        var body = BODY.getBytes(StandardCharsets.UTF_8);
        when(access.permissions(7)).thenReturn(new AdminPermissions(Set.of("editor"),
                Set.of("game:command:list", "game:command:edit")));
        assertEquals(403, assertThrows(BizException.class, () -> controller.updateCommand(body, actor)).getErrorCode());
        assertThrows(BizException.class, () -> controller.updateCommand(body, null));
        verifyNoInteractions(mapper);
        when(access.permissions(7)).thenReturn(new AdminPermissions(Set.of("root"), Set.of(AdminPermissions.ROOT)));
        assertEquals(4, controller.updateCommand(body, actor).getData().getLevel());
    }

    @Test void staleEditorsAndChangedDefinitionsCannotOverwriteSettings() {
        for (var invalid : List.of(change(-1, true), change(7, true), change(2, true),
                new Edit(9, "probe", "Probe", 2, 2, null, 3, true),
                new Edit(9, "another", "Probe", 2, 2, true, 3, true),
                new Edit(9, "probe", "Replaced", 2, 2, true, 3, true),
                new Edit(9, "probe", "Probe", 3, 2, true, 3, true))) {
            assertThrows(BizException.class, () -> service.updateCommand(invalid));
        }
        when(mapper.countBySyntax("probe")).thenReturn(2);
        assertThrows(BizException.class, () -> service.updateCommand(change(4, true)));
        when(mapper.lockCommand(9)).thenReturn(row(4, true), row(2, false), null);
        for (int i = 0; i < 3; i++) assertThrows(BizException.class, () -> service.updateCommand(change(1, true)));
        verify(mapper, never()).updateSettings(anyInt(), anyInt(), anyBoolean(), anyInt(), anyBoolean());
    }

    @Test void publishOnlyAfterCommitAndKeepPreviouslyOpenedHelpConsistent() {
        when(mapper.selectAll()).thenReturn(List.of(row(2, true)));
        service.loadCommands();
        var before = service.findCommand("probe");
        var help = service.getCommandsNameDesc();
        doAnswer(call -> {
            assertSame(before, service.findCommand("probe"));
            assertSame(help, service.getCommandsNameDesc());
            return null;
        }).when(tx).commit(any());
        service.updateCommand(change(4, true));
        assertEquals(2, before.getRank());
        assertEquals(4, service.findCommand("probe").getRank());
        assertEquals(List.of("probe"), help.get(2).getLeft());
        assertEquals(List.of("probe help"), help.get(2).getRight());
        assertTrue(service.getCommandsNameDesc().get(2).getLeft().isEmpty());
        assertEquals(List.of("probe"), service.getCommandsNameDesc().get(4).getLeft());
        verify(tx).commit(any());
    }

    @Test void failedCommitOrFailedConditionalUpdateLeaveLivePermissionsUntouched() {
        when(mapper.selectAll()).thenReturn(List.of(row(2, true)));
        service.loadCommands();
        doThrow(new TransactionSystemException("rollback")).when(tx).commit(any());
        assertThrows(TransactionSystemException.class, () -> service.updateCommand(change(4, true)));
        assertEquals(2, service.findCommand("probe").getRank());
        when(mapper.updateSettings(9, 4, true, 2, true)).thenReturn(0);
        assertThrows(BizException.class, () -> service.updateCommand(change(4, true)));
        assertEquals(2, service.findCommand("probe").getRank());
        verify(tx).rollback(any());
    }

    @Test void restartHonoursDisabledRowsLevelZeroAndBuiltinsWithoutDatabaseRows() {
        assertTrue(CommandsExecutor.getInstance().definitions().containsKey("mapwarp"));
        when(mapper.selectAll()).thenReturn(List.of(row(2, true)));
        service.loadCommands();
        when(mapper.updateSettings(9, 2, false, 2, true)).thenReturn(1);
        service.updateCommand(change(2, false));
        assertNull(service.findCommand("probe"));
        assertTrue(service.getCommandsNameDesc().get(2).getLeft().isEmpty());
        when(mapper.selectAll()).thenReturn(List.of(row(2, false)));
        service.loadCommands();
        assertNull(service.findCommand("probe"));
        assertNotNull(service.findCommand("builtin"));
        when(mapper.lockCommand(9)).thenReturn(row(2, false));
        when(mapper.updateSettings(9, 0, true, 2, false)).thenReturn(1);
        service.updateCommand(new Edit(9, "probe", "Probe", 2, 2, false, 0, true));
        assertEquals(0, service.findCommand("probe").getRank());
        when(mapper.selectAll()).thenReturn(List.of(row(0, true)));
        service.loadCommands();
        assertEquals(0, service.findCommand("probe").getRank());
        assertEquals(2, service.getCommandsNameDesc().get(0).getLeft().size());
    }

    @Test void unknownImplementationsAndDuplicateDefinitionsCannotShadowBuiltins() {
        var invalid = row(0, true);
        invalid.setClazz("Other");
        when(mapper.selectAll()).thenReturn(List.of(invalid));
        service.loadCommands();
        assertNull(service.findCommand("probe"));
        when(mapper.selectAll()).thenReturn(List.of(row(0, true), row(4, true)));
        service.loadCommands();
        assertNull(service.findCommand("probe"));
        assertNotNull(service.findCommand("builtin"));
    }
}
