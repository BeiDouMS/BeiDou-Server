package org.gms.management;

import org.gms.constants.game.GameConstants;
import org.gms.dao.mapper.AccountAdminMapper;
import org.gms.dao.mapper.AccountAdminMapper.Member;
import org.gms.dao.mapper.AccountAdminMapper.State;
import org.gms.dao.mapper.ManagementAccessMapper;
import org.gms.exception.BizException;
import org.gms.model.dto.AddAccountDTO;
import org.gms.model.dto.UpdateAccountByGmDTO;
import org.gms.net.server.Server;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.portal.PortalSessions;
import org.gms.service.AccountService;
import org.gms.service.UserDetailsImpl;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** 游戏账号维护，不接受若依用户 ID。先锁账号、岗位、角色，再校验游戏内存及快照。 */
@Service
public class AccountAdminService {
    public enum Action { EDIT, RESET, BAN, UNBAN, REMOVE }

    public record Profile(String nick, Integer gender, Integer mute, Integer language, Integer characterslots,
                          String birthday, String email, String newPwd, String pin, String pic) {
        @Override public String toString() { return "Account profile"; }
    }
    public record Change(Integer id, String name, String version, String reason, String confirmation, Profile profile) {}
    public record View(int id, String name, String version, int loggedin, boolean banned, boolean online,
                       boolean canReset, boolean unused, int minimumSlots, boolean sensitive,
                       String nick, int gender, int mute, int language, int characterslots, String birthday, String email) {}

    private final AccountAdminMapper mapper;
    private final ManagementAccessMapper roles;
    private final AccessService access;
    private final AccountService accounts;
    private final PortalSessions portal;
    private final TransactionTemplate writes;
    private final byte[] salt = new byte[32];

    public AccountAdminService(AccountAdminMapper mapper, ManagementAccessMapper roles, AccessService access,
                               AccountService accounts, PortalSessions portal, PlatformTransactionManager tx) {
        this.mapper = mapper;
        this.roles = roles;
        this.access = access;
        this.accounts = accounts;
        this.portal = portal;
        this.writes = new TransactionTemplate(tx);
        this.writes.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.writes.setTimeout(8);
        new SecureRandom().nextBytes(salt);
    }

    public void register(AddAccountDTO data) {
        require(data != null && data.getName() != null && data.getName().matches("[a-zA-Z0-9_-]{6,13}")
                && data.getPassword() != null && data.getPassword().matches("[!-~]{6,72}")
                && data.getBirthday() != null && data.getBirthday().toLocalDate().getYear() >= 1900
                && !data.getBirthday().toLocalDate().isAfter(LocalDate.now())
                && data.getLanguage() != null && (data.getLanguage() == 2 || data.getLanguage() == 3), "invalid");
        try {
            accounts.addAccount(data);
        } catch (BizException ex) {
            throw ex;
        } catch (NoSuchAlgorithmException | RuntimeException ex) {
            throw error("failed");
        }
    }

    public View view(int id, UserDetailsImpl actor) {
        var grants = authorize(actor, id, "game:account:list");
        var row = account(id, false);
        var members = members(id, false);
        boolean active = active(id, members);
        boolean root = grants.can(AdminPermissions.INTERNAL);
        return new View(row.id(), row.name(), version(row, members), row.loggedin(), row.banned() != 0,
                active, !active && row.stale() == 1, row.unused() == 1 && members.isEmpty(),
                minimumSlots(members), root, row.nick(), row.gender(), row.mute(), row.language(), row.characterslots(),
                root ? row.birthday() : null, root ? row.email() : null);
    }

    private AdminPermissions authorize(UserDetailsImpl actor, Integer id, String permission) {
        require(id != null && id > 0, "invalid");
        require(actor != null && actor.getId() != null && actor.getId() > 0 && !id.equals(actor.getId()), "protected");
        var grants = access.permissions(actor.getId());
        require(grants.can(permission), "protected");
        return grants;
    }

    private State account(int id, boolean lock) {
        var row = lock ? mapper.lock(id) : mapper.find(id);
        require(row != null && row.id() == id && row.name() != null && !row.name().isBlank()
                && row.stamp() != null, "conflict");
        require(row.webadmin() == 0 && (lock ? roles.lockAssignments(id).isEmpty()
                : roles.permissions(id).isEmpty()), "protected");
        return row;
    }

    private List<Member> members(int id, boolean lock) {
        var members = lock ? mapper.lockMembers(id) : mapper.members(id);
        require(members.stream().noneMatch(member -> member.gm() != 0), "protected");
        return members;
    }

    private static int minimumSlots(List<Member> members) {
        var counts = new HashMap<Integer, Integer>();
        int minimum = 1;
        for (Member member : members) minimum = Math.max(minimum, counts.merge(member.world(), 1, Integer::sum));
        return minimum;
    }

    boolean active(int accountId, List<Member> members) {
        var server = Server.getInstance();
        if (server.hasActiveLogin(accountId) || SessionCoordinator.getInstance().isAccountOnline(accountId)) return true;
        var worlds = server.getWorlds();
        if (worlds.isEmpty()) return true;
        return worlds.stream().anyMatch(world -> members.stream().anyMatch(member ->
                world.getPlayerStorage().getCharacterById(member.id()) != null));
    }

    // 只返回当前进程签发的版本标识，不能用浏览器拿到的标识推断凭据或复用旧快照。
    private String version(State row, List<Member> members) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update(salt);
            digest.update(row.stamp().getBytes(StandardCharsets.UTF_8));
            digest.update((byte) row.banned());
            digest.update(members.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw error("failed");
        }
    }

    public void change(Action action, Change change, UserDetailsImpl actor) {
        require(change != null && change.name() != null && !change.name().isBlank()
                && change.version() != null && change.version().matches("[a-f0-9]{64}"), "invalid");
        require((action == Action.EDIT) == (change.profile() != null)
                && (action == Action.BAN) == (change.reason() != null)
                && (action == Action.REMOVE) == (change.confirmation() != null), "invalid");
        if (action == Action.REMOVE) require(change.name().equals(change.confirmation()), "invalid");
        apply(action, change, actor, false, null);
    }

    /** 历史接口无版本字段，仅允许原有负责人。兼容操作也必须走相同的离线、岗位和资产保护。 */
    public void legacy(Action action, int id, String reason, UpdateAccountByGmDTO dto, UserDetailsImpl actor) {
        AdminAssetAudit.target("account", id);
        require(action != Action.REMOVE, "assets");
        require((action == Action.EDIT) == (dto != null), "invalid");
        var profile = dto == null ? null : new Profile(dto.getNick(), dto.getGender(), dto.getMute(),
                dto.getLanguage(), dto.getCharacterslots(), Objects.toString(dto.getBirthday(), null),
                dto.getEmail(), optional(dto.getNewPwd()), optional(dto.getPin()), optional(dto.getPic()));
        apply(action, new Change(id, null, null, reason, null, profile), actor, true, dto);
    }

    private static String optional(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    private void apply(Action action, Change change, UserDetailsImpl actor, boolean legacy, UpdateAccountByGmDTO dto) {
        var grants = authorize(actor, change.id(), legacy ? AdminPermissions.INTERNAL :
                "game:account:" + action.name().toLowerCase(Locale.ROOT));
        int id = change.id();
        if (action == Action.BAN) require(text(change.reason(), 160) && !change.reason().isBlank(), "invalid");
        var profile = change.profile();
        if (profile != null) validate(profile, grants.can(AdminPermissions.INTERNAL));
        // 加密可能耗时，在持有游戏存档锁之前完成。
        String hash = profile == null || profile.newPwd() == null ? null : encrypt(profile.newPwd());
        try {
            writes.executeWithoutResult(status -> {
                State row = account(id, true);
                var members = members(id, true);
                if (!legacy) require(row.name().equals(change.name())
                        && version(row, members).equals(change.version()), "conflict");
                require(!active(id, members), "online");
                if (action == Action.RESET) {
                    require(row.stale() == 1 && (row.loggedin() == 1 || row.loggedin() == 2), "online");
                } else {
                    require(row.loggedin() == 0, "online");
                }
                int changed = switch (action) {
                    case EDIT -> {
                        if (dto != null) {
                            require(dto.getWebadmin() == null || dto.getWebadmin() == 0, "protected");
                            require(mapper.unchangedBalances(id, dto.getNxCredit(), dto.getNxPrepaid(),
                                    dto.getMaplePoint(), dto.getRewardpoints(), dto.getVotepoints()) == 1, "protected");
                        }
                        require(profile.characterslots() >= minimumSlots(members), "invalid");
                        yield mapper.edit(id, profile.nick(), profile.gender(), profile.mute(), profile.language(),
                                profile.characterslots(), profile.birthday(), profile.email(), hash, profile.pin(), profile.pic());
                    }
                    case RESET -> mapper.reset(id);
                    case BAN -> {
                        require(row.banned() == 0, "conflict");
                        yield mapper.ban(id, change.reason().strip());
                    }
                    case UNBAN -> {
                        require(row.banned() == 1, "conflict");
                        int result = mapper.unban(id);
                        require(result == 1, "conflict");
                        mapper.clearMacBans(id);
                        mapper.clearIpBans(id);
                        yield result;
                    }
                    case REMOVE -> {
                        require(row.unused() == 1 && members.isEmpty() && row.banned() == 0
                                && !mapper.referenced(id, row.name()), "assets");
                        yield mapper.removeUnused(id);
                    }
                };
                require(changed == 1, "conflict");
            });
            if (action == Action.BAN || action == Action.UNBAN || action == Action.REMOVE || hash != null
                    || (profile != null && (profile.pin() != null || profile.pic() != null))) {
                portal.revokeAccount(id);
            }
        } catch (BizException e) {
            throw e;
        } catch (RuntimeException e) {
            // 不将数据库参数、旧资料或凭据送入业务异常和日志。
            throw error("failed");
        }
    }

    private String encrypt(String pwd) {
        try {
            return accounts.encryptPassword(pwd);
        } catch (NoSuchAlgorithmException | RuntimeException e) {
            throw error("failed");
        }
    }

    static void validate(Profile p, boolean root) {
        require(root || (p.birthday() == null && p.email() == null && p.newPwd() == null
                && p.pin() == null && p.pic() == null), "protected");
        require((p.nick() == null || text(p.nick(), 20)) && p.gender() != null
                && (p.gender() == 0 || p.gender() == 1 || p.gender() == 10)
                && p.mute() != null && (p.mute() == 0 || p.mute() == 1)
                && p.language() != null && (p.language() == 2 || p.language() == 3)
                && p.characterslots() != null && p.characterslots() > 0
                && p.characterslots() <= GameConstants.MAX_CHARACTER_SLOTS, "invalid");
        if (p.email() != null && !p.email().isEmpty()) {
            require(text(p.email(), 45) && p.email().matches("[^\\s@]+@[^\\s@]+"), "invalid");
        }
        if (p.birthday() != null) {
            try {
                var date = LocalDate.parse(p.birthday());
                require(date.getYear() >= 1900 && !date.isAfter(LocalDate.now()), "invalid");
            } catch (DateTimeParseException ex) {
                throw error("invalid");
            }
        }
        if (p.newPwd() != null) require(p.newPwd().matches("[!-~]{6,72}"), "invalid");
        if (p.pin() != null) require(p.pin().matches("[0-9]{4}"), "invalid");
        if (p.pic() != null) require(p.pic().matches("[0-9]{6}"), "invalid");
    }

    private static boolean text(String value, int limit) {
        return value != null && value.length() <= limit && value.chars().noneMatch(java.lang.Character::isISOControl);
    }

    private static void require(boolean ok, String key) {
        if (!ok) throw error(key);
    }

    static BizException error(String key) {
        int code = switch (key) {
            case "protected" -> 403;
            case "invalid" -> 400;
            case "assets", "conflict", "online" -> 409;
            default -> 500;
        };
        return new BizException(code, I18nUtil.getExceptionMessage("management.account." + key));
    }
}
