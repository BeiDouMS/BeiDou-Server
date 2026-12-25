package org.gms.service;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.gms.client.Character;
import org.gms.client.command.Command;
import org.gms.client.command.CommandsExecutor;
import org.gms.client.command.CommandsExecutor.Definition;
import org.gms.dao.entity.CommandInfoDO;
import org.gms.dao.mapper.CommandInfoMapper;
import org.gms.exception.BizException;
import org.gms.model.dto.CommandReqDTO;
import org.gms.net.server.Server;
import org.gms.net.server.channel.Channel;
import org.gms.scripting.portal.PortalScriptManager;
import org.gms.server.maps.MapleMap;
import org.gms.util.I18nUtil;
import org.gms.util.Pair;
import org.gms.util.RequireUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class CommandService {
    private final CommandInfoMapper commandInfoMapper;
    private final PlatformTransactionManager transactionManager;
    private final Map<String, Definition> definitions = CommandsExecutor.getInstance().definitions();

    public record Edit(Integer id, String syntax, String clazz, Integer defaultLevel,
                       Integer expectedLevel, Boolean expectedEnabled, Integer level, Boolean enabled) {}
    private record Registry(Map<String, Command> commands, List<Pair<List<String>, List<String>>> help) {}
    private record Change(CommandInfoDO row, Registry next) {}

    // 读路径不取锁。已经取得的实例不会被改级，进行中的 NPC 会话仍能读取配对的名称与说明。
    private volatile Registry current = registry(Map.of());

    public Command findCommand(String name) {
        return current.commands().get(name);
    }

    public List<Pair<List<String>, List<String>>> getCommandsNameDesc() {
        return current.help();
    }

    private static Registry registry(Map<String, Command> commands) {
        List<Pair<List<String>, List<String>>> help = new ArrayList<>();
        for (int i = 0; i <= 6; i++) help.add(new Pair<>(new ArrayList<>(), new ArrayList<>()));
        commands.forEach((name, command) -> {
            var group = help.get(command.getRank());
            group.getLeft().add(name);
            group.getRight().add(Objects.toString(command.getDescription(), ""));
        });
        help.replaceAll(row -> new Pair<>(List.copyOf(row.getLeft()), List.copyOf(row.getRight())));
        return new Registry(Map.copyOf(commands), List.copyOf(help));
    }

    private static boolean validLevel(Integer level) {
        return level != null && level >= 0 && level <= 6;
    }

    private static boolean matches(Definition definition, CommandInfoDO row) {
        return definition != null && Objects.equals(definition.rank(), row.getDefaultLevel())
                && definition.type().getSimpleName().equals(row.getClazz());
    }

    // 只从内置注册表实例化类型，不从数据库或请求体加载任意类。
    private static Command create(Definition definition, int rank) {
        try {
            Command command = definition.type().getDeclaredConstructor().newInstance();
            command.setRank(rank);
            return command;
        } catch (ReflectiveOperationException | LinkageError failure) {
            return null;
        }
    }

    private String description(CommandInfoDO row) {
        var definition = definitions.get(row.getSyntax().toLowerCase(Locale.ROOT));
        Command command = matches(definition, row) ? create(definition, definition.rank()) : null;
        return command == null ? I18nUtil.getExceptionMessage("COMMAND_EDIT_UNAVAILABLE") : command.getDescription();
    }

    // 加载和编辑共享同一写锁。命令表没有覆盖的内置指令（例如 mapwarp）仍按内置规则运行。
    public synchronized void loadCommands() {
        Map<String, CommandInfoDO> settings = new HashMap<>();
        Set<String> duplicates = new HashSet<>();
        for (var row : commandInfoMapper.selectAll()) {
            String name = row.getSyntax().toLowerCase(Locale.ROOT);
            if (settings.putIfAbsent(name, row) != null) duplicates.add(name);
        }
        Map<String, Command> commands = new LinkedHashMap<>();
        definitions.forEach((name, definition) -> {
            CommandInfoDO row = settings.get(name);
            if (row != null && !row.isEnabled()) return;
            if (row != null && (duplicates.contains(name) || !matches(definition, row) || !validLevel(row.getLevel()))) {
                log.warn(I18nUtil.getLogMessage("CommandService.loadCommands.warn3"), name);
                return;
            }
            Command command = create(definition, row == null ? definition.rank() : row.getLevel());
            if (command == null) log.warn(I18nUtil.getLogMessage("CommandService.loadCommands.warn3"), name);
            else commands.put(name, command);
        });
        current = registry(commands);
        log.info(I18nUtil.getLogMessage("CommandService.loadCommands.info1"), commands.size());
    }

    public Page<CommandReqDTO> getCommandListFromDB(CommandReqDTO request) {
        if (request == null || request.getPageNo() == null || request.getPageNo() < 1
                || request.getPageSize() == null || request.getPageSize() < 1 || request.getPageSize() > 100) {
            throw error("COMMAND_EDIT_INVALID");
        }
        QueryWrapper queryWrapper = QueryWrapper.create().orderBy("id", true);
        if (request.getLevelList() != null && !request.getLevelList().isEmpty()) {
            queryWrapper.in("level", request.getLevelList());
        } else if (request.getLevel() != null && request.getLevel() != -1) {
            queryWrapper.eq("level", request.getLevel());
        }
        if (request.getDefaultLevelList() != null && !request.getDefaultLevelList().isEmpty()) {
            queryWrapper.in("default_level", request.getDefaultLevelList());
        } else if (request.getDefaultLevel() != null && request.getDefaultLevel() != -1) {
            queryWrapper.eq("default_level", request.getDefaultLevel());
        }
        if (!RequireUtil.isEmpty(request.getSyntax())) queryWrapper.like("syntax", request.getSyntax());

        if (request.getEnabled() != null) queryWrapper.eq("enabled", request.getEnabled());
        Page<CommandInfoDO> commandInfoDOPage = commandInfoMapper.paginateWithRelations(request.getPageNo(), request.getPageSize(), queryWrapper);
        return new Page<>(
                commandInfoDOPage.getRecords().stream()
                        .map(record -> {
                            // 显式声明返回值类型
                            CommandReqDTO build = CommandReqDTO.builder()
                                    .id(record.getId())
                                    .level(record.getLevel())
                                    .syntax(record.getSyntax())
                                    .defaultLevel(record.getDefaultLevel())
                                    .clazz(record.getClazz())
                                    .enabled(record.isEnabled())
                                    .description(description(record))
                                    .build();
                            build.setPageNo(null);
                            build.setPageSize(null);
                            return build;
                        })
                        .toList(),
                commandInfoDOPage.getPageNumber(),
                commandInfoDOPage.getPageSize(),
                commandInfoDOPage.getTotalRow()
        );
    }

    private static BizException error(String code) {
        return new BizException(I18nUtil.getExceptionMessage(code));
    }

    public synchronized CommandInfoDO updateCommand(Edit edit) {
        if (edit == null || edit.id() == null || edit.id() <= 0 || edit.syntax() == null || edit.syntax().isBlank()
                || edit.clazz() == null || !validLevel(edit.defaultLevel()) || !validLevel(edit.level())
                || !validLevel(edit.expectedLevel()) || edit.enabled() == null || edit.expectedEnabled() == null) {
            throw error("COMMAND_EDIT_INVALID");
        }

        // 低频的管理写入串行至提交结束。事务内先准备完整快照，提交失败时不会修改线上权限。
        var tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Change change = Objects.requireNonNull(tx.execute(status -> prepare(edit)));
        current = change.next();
        return change.row();
    }

    private Change prepare(Edit edit) {
        CommandInfoDO row = commandInfoMapper.lockCommand(edit.id());
        if (row == null || !edit.syntax().equals(row.getSyntax()) || !edit.clazz().equals(row.getClazz())
                || !edit.defaultLevel().equals(row.getDefaultLevel()) || !edit.expectedLevel().equals(row.getLevel())
                || edit.expectedEnabled() != row.isEnabled()) {
            throw error("COMMAND_EDIT_CONFLICT");
        }
        String name = row.getSyntax().toLowerCase(Locale.ROOT);
        Definition definition = definitions.get(name);
        if (!matches(definition, row) || commandInfoMapper.countBySyntax(row.getSyntax()) != 1) {
            throw error("COMMAND_EDIT_UNAVAILABLE");
        }
        if (edit.enabled() == row.isEnabled() && edit.level().equals(row.getLevel())) {
            throw error("COMMAND_EDIT_INVALID");
        }
        var commands = new TreeMap<>(current.commands());
        if (edit.enabled()) {
            Command command = create(definition, edit.level());
            if (command == null) throw error("COMMAND_EDIT_UNAVAILABLE");
            commands.put(name, command);
        } else {
            commands.remove(name);
        }
        Registry next = registry(commands);
        if (commandInfoMapper.updateSettings(row.getId(), edit.level(), edit.enabled(), row.getLevel(), row.isEnabled()) != 1) {
            throw error("COMMAND_EDIT_CONFLICT");
        }
        var saved = CommandInfoDO.builder().id(row.getId()).syntax(row.getSyntax()).clazz(row.getClazz())
                .defaultLevel(row.getDefaultLevel()).level(edit.level()).enabled(edit.enabled()).build();
        return new Change(saved, next);
    }

    public void reloadEventsByGMCommand() {
        //执行ReloadEventsCommand中的execute方法
        for (Channel ch : Server.getInstance().getAllChannels()) {
            ch.reloadEventScriptManager();
        }
        log.info(I18nUtil.getMessage("ReloadEventsCommand.message2"));

    }

    public void reloadPortalsByGMCommand() {
        PortalScriptManager.getInstance().reloadPortalScripts();
        log.info(I18nUtil.getMessage("ReloadPortalsCommand.message2"));
    }


    public void reloadMapsByGMCommand() {
        Server.getInstance().getWorlds().forEach(world -> {
            world.getChannels().forEach(channel -> {
                Map<Integer, MapleMap> maps = channel.getMapFactory().getMaps();
                maps.forEach((mapid, map) -> {
                    List<Character> allPlayers = map.getAllPlayers();
                    MapleMap newMap = channel.getMapFactory().resetMap(mapid);
                    String message = I18nUtil.getMessage("ReloadMapCommand.message2");
                    allPlayers.forEach(chr -> {
                        int callerid = chr.getId();
                        chr.saveLocationOnWarp();
                        chr.changeMap(newMap);
                        if (chr.getId() != callerid) {
                            chr.dropMessage(message);
                        }
                    });
                });
            });
        });
        log.info(I18nUtil.getMessage("ReloadMapCommand.message1"));
        }

    }


