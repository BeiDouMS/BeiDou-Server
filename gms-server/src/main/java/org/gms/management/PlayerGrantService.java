package org.gms.management;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.gms.constants.inventory.ItemConstants;
import org.gms.dao.mapper.PlayerGrantMapper;
import org.gms.dao.mapper.PlayerGrantMapper.Row;
import org.gms.exception.BizException;
import org.gms.model.dto.GiveResourceReqDTO;
import org.gms.model.dto.SubmitBody;
import org.gms.service.GiveService;
import org.gms.util.I18nUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** 在线奖励会改动游戏内存。先独立提交占位，再且仅由占位方调用一次原有发放逻辑。 */
@Service
public class PlayerGrantService {
    public record Form(String previous, GiveResourceReqDTO grant) {}
    public record Check(String requestId) {}
    public record Receipt(String requestId, String state, Map<String, Object> grant) {}
    private record Reservation(Row replay) {}
    private static final Pattern UUID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    // 只读取 DTO 字段，避免 Lombok 的 getPAtk 等生成大小写不同的重复属性。
    @JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY, getterVisibility = JsonAutoDetect.Visibility.NONE,
            isGetterVisibility = JsonAutoDetect.Visibility.NONE, setterVisibility = JsonAutoDetect.Visibility.NONE)
    private abstract static class GrantFields {}

    private static final JsonMapper JSON = JsonMapper.builder()
            .addMixIn(GiveResourceReqDTO.class, GrantFields.class)
            .serializationInclusion(JsonInclude.Include.NON_NULL)
            .enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .build();

    private final PlayerGrantMapper mapper;
    private final GiveService give;
    private final TransactionTemplate independent;

    public PlayerGrantService(PlayerGrantMapper mapper, GiveService give, PlatformTransactionManager manager) {
        this.mapper = mapper;
        this.give = give;
        independent = new TransactionTemplate(manager);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        independent.setTimeout(5);
    }

    /** 发放报文单独严格解析，拒绝伪造 actor、重复键和会被截断成全服 ID 0 的小数。 */
    static <T> SubmitBody<T> parse(byte[] body, Class<T> type) {
        require(body != null && body.length <= 8192, "invalid");
        try {
            SubmitBody<T> request = JSON.readValue(body, JSON.getTypeFactory().constructParametricType(SubmitBody.class, type));
            require(request != null && request.getData() != null, "invalid");
            return request;
        } catch (IOException e) {
            throw error("invalid");
        }
    }

    public Receipt latest(int admin) {
        return independent.execute(status -> {
            require(mapper.lockOwner(admin) != null, "denied");
            return receipt(mapper.latest(admin));
        });
    }

    public Receipt submit(int admin, String id, Form form) {
        require(uuid(id) && form != null && ("".equals(form.previous()) || uuid(form.previous())), "invalid");
        validate(form.grant());
        String payload = JSON.valueToTree(form.grant()).toString();
        Reservation reservation = independent.execute(status -> {
            require(mapper.lockOwner(admin) != null, "denied");
            Row existing = mapper.find(admin, id);
            if (existing != null) {
                require(existing.previous().equals(form.previous()) && existing.payload().equals(payload), "conflict");
                return new Reservation(existing);
            }
            Row last = mapper.latest(admin);
            require(last == null ? form.previous().isEmpty() :
                    form.previous().equals(last.requestId()) &&
                    ("ACCEPTED".equals(last.state()) || "CHECKED".equals(last.state())), "conflict");
            require(mapper.reserve(admin, id, form.previous(), payload) == 1, "conflict");
            return new Reservation(null);
        });
        if (Objects.requireNonNull(reservation).replay() != null) return receipt(reservation.replay());

        // 发放可能已部分生效。异常一律等待人工核对，绝不自动重放。
        try {
            give.give(form.grant());
        } catch (Exception failure) {
            String type = failure.getClass().getName();
            return finish(admin, id, "UNKNOWN", type.substring(0, Math.min(type.length(), 255)));
        }
        return finish(admin, id, "ACCEPTED", null);
    }

    private Receipt finish(int admin, String id, String state, String failureClass) {
        // 回写失败时保留已提交的 PROCESSING，不把占位再交给其他工作线程。
        return independent.execute(status -> {
            require(mapper.finish(admin, id, state, failureClass) == 1, "conflict");
            return receipt(mapper.find(admin, id));
        });
    }

    public Receipt check(int admin, Check form) {
        require(form != null && uuid(form.requestId()), "invalid");
        return independent.execute(status -> {
            require(mapper.lockOwner(admin) != null, "denied");
            require(mapper.check(admin, form.requestId()) == 1, "conflict");
            return receipt(mapper.find(admin, form.requestId()));
        });
    }

    private static Receipt receipt(Row row) {
        if (row == null) return null;
        try {
            return new Receipt(row.requestId(), row.state(), JSON.readValue(row.payload(), new TypeReference<>() {}));
        } catch (IOException e) {
            throw error("conflict");
        }
    }

    static void validate(GiveResourceReqDTO grant) {
        require(grant != null && grant.getPlayerId() != null && grant.getPlayerId() >= 0
                && grant.getType() != null, "invalid");
        boolean all = grant.getPlayerId() == 0;
        int type = grant.getType();
        require(all ? type <= 6 && grant.getWorldId() == null && grant.getPlayer() == null
                : Integer.valueOf(0).equals(grant.getWorldId()) && grant.getPlayer() != null &&
                !grant.getPlayer().isBlank() && grant.getPlayer().length() <= 64, "invalid");
        Integer quantity = grant.getQuantity();
        Integer item = grant.getId();
        Float rate = grant.getRate();
        boolean valid = switch (type) {
            case 0, 1, 2, 3, 4 -> quantity != null && quantity != 0;
            case 5 -> item != null && item >= 2000000 && item <= 5999999 && (!all || !ItemConstants.isPet(item))
                    && quantity != null && quantity > 0 && quantity <= Short.MAX_VALUE;
            case 6 -> item != null && item >= 1000000 && item <= 1999999 && grant.getUpgradeSlot() != null
                    && grant.getUpgradeSlot() >= 0 && grant.getExpire() != null
                    && grant.getExpire() >= -1 && grant.getExpire() <= Integer.MAX_VALUE
                    && grant.getStr() != null && grant.getDex() != null && grant.get_int() != null
                    && grant.getLuk() != null && grant.getHp() != null && grant.getMp() != null
                    && grant.getPAtk() != null && grant.getMAtk() != null && grant.getPDef() != null
                    && grant.getMDef() != null && grant.getAcc() != null && grant.getAvoid() != null
                    && grant.getHands() != null && grant.getSpeed() != null && grant.getJump() != null;
            case 7, 8, 9 -> rate != null && Float.isFinite(rate) && rate > 0;
            case 11 -> quantity != null && quantity >= 0 && quantity <= 127;
            case 12 -> quantity != null && quantity >= -30000 && quantity <= 30000;
            default -> false;
        };
        require(valid, "invalid");
    }

    private static boolean uuid(String id) {
        return id != null && UUID.matcher(id).matches();
    }

    private static BizException error(String key) {
        return new BizException(I18nUtil.getExceptionMessage("adminweb." + key));
    }

    private static void require(boolean valid, String key) {
        if (!valid) throw error(key);
    }
}
