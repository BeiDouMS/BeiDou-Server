package org.gms.portal.commerce;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.Setter;
import org.gms.exception.BizException;
import org.gms.util.I18nUtil;
import org.springframework.context.i18n.LocaleContextHolder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/** 管理请求与玩家请求分开建模。玩家请求不接收价格、账号或发货信息。 */
public final class Commerce {
    private Commerce() {}

    public static final String AWAITING = "AWAITING_PAYMENT";
    public static final String REVIEW = "REVIEW";
    public static final String PENDING = "PENDING_DELIVERY";
    public static final String DELIVERED = "DELIVERED";
    public static final String REJECTED = "REJECTED";
    public static final String CANCELLED = "CANCELLED";

    public record Purchase(int characterId, long productId, int version, String idempotencyKey) {}
    public record Redemption(int characterId, String code, String idempotencyKey) {
        @Override public String toString() { return "Redemption[characterId=" + characterId + "]"; }
    }
    public record Collection(String paymentRef, int price, String reason) {
        @Override public String toString() { return "Collection[redacted]"; }
    }
    public record Review(Boolean approve, String reason) {}
    public record Action(String reason) {}
    public record Page<T>(List<T> records, long totalRow) {}
    public record Catalog(int characterId, int balance, int totalSponsor, String membershipUntil, List<Product> products) {}
    public record Summary(String status, long count, long amount, long price) {}
    public record Audit(String action, String actor, String detail, Timestamp createdAt) {}

    @Getter @Setter
    public static class Product {
        private Long id;
        private String kind;
        private String title;
        private String description;
        private int price;
        private int amount;
        private int durationDays;
        private Long giftBagId;
        private boolean enabled;
        private int version;
        @JsonIgnore private String rewardHash;
    }

    @Getter @Setter
    public static class Trade {
        private String orderNo;
        private int accountId;
        private int characterId;
        private String requestKey;
        private String fingerprint;
        private String kind;
        private Long productId;
        private Integer productVersion;
        private String title;
        private int price;
        private int amount;
        private int durationDays;
        private Long giftBagId;
        private String grantKey;
        private String status;
        private String paymentRef;
        private Integer receivedBy;
        private Integer reviewedBy;
        private String reason;
        private Timestamp createdAt;
        private Timestamp updatedAt;
        private String packageIds;
    }

    public record OrderView(String orderNo, String kind, String title, int characterId,
                            int price, int amount, String status, String createdAt, String updatedAt,
                            String reason, Integer accountId, Integer receivedBy, Integer reviewedBy,
                            String paymentRef, String packageIds) {
        @Override public String toString() { return "OrderView[orderNo=" + orderNo + ",status=" + status + "]"; }

        static OrderView of(Trade order, boolean admin) {
            return new OrderView(order.getOrderNo(), order.getKind(), order.getTitle(), order.getCharacterId(),
                    order.getPrice(), order.getAmount(), order.getStatus(), order.getCreatedAt().toInstant().toString(),
                    order.getUpdatedAt().toInstant().toString(), admin ? order.getReason() : null,
                    admin ? order.getAccountId() : null, admin ? order.getReceivedBy() : null,
                    admin ? order.getReviewedBy() : null, admin ? order.getPaymentRef() : null, order.getPackageIds());
        }
    }

    @Getter @Setter
    public static class Parcel {
        private int id;
        private int characterId;
        private int mesos;
        private String orderNo;
    }

    static String iso(Long millis) {
        return millis == null ? null : Instant.ofEpochMilli(millis).toString();
    }

    static String text(String key) {
        Locale language = LocaleContextHolder.getLocale();
        Locale locale = "en".equals(language.getLanguage()) ? Locale.US : Locale.SIMPLIFIED_CHINESE;
        return I18nUtil.getExceptionMessage(locale, "commerce." + key);
    }

    static BizException error(String key) {
        return BizException.illegalArgument(text(key));
    }

    static void check(boolean valid, String key) {
        if (!valid) throw error(key);
    }

    static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static String bounded(String value, int length) {
        check(value != null && !value.isBlank() && value.length() <= length
                && value.chars().noneMatch(Character::isISOControl), "invalid");
        return value.trim();
    }

    static String key(String value) {
        check(value != null && value.matches("[A-Za-z0-9_-]{8,96}"), "invalid");
        return value;
    }

    static String code(String value) {
        check(value != null && value.trim().matches("[A-Fa-f0-9]{20}"), "code");
        return value.trim().toUpperCase(Locale.ROOT);
    }

    static String reference(String raw) {
        String ref = bounded(raw, 96).toUpperCase(Locale.ROOT);
        check(ref.matches("[A-Z0-9][A-Z0-9._:/-]{3,95}"), "reference");
        return ref;
    }

    static void validate(Product p) {
        check(p != null && p.getKind() != null && p.getPrice() >= 0 && p.getAmount() >= 0
                && p.getDurationDays() >= 0 && p.getDurationDays() <= 3660, "invalid");
        p.setTitle(bounded(p.getTitle(), 80));
        String description = p.getDescription();
        p.setDescription(description == null || description.isBlank() ? "" : bounded(description, 300));
        if (Long.valueOf(0).equals(p.getGiftBagId())) p.setGiftBagId(null);
        check(switch (p.getKind()) {
            case "GIFT", "EXCHANGE" -> p.getGiftBagId() != null && p.getGiftBagId() > 0
                    && p.getDurationDays() == 0 && p.getAmount() == 0
                    && ("GIFT".equals(p.getKind()) ? p.getPrice() == 0 : p.getPrice() > 0);
            case "MEMBER" -> p.getPrice() > 0 && p.getDurationDays() > 0 && p.getAmount() == 0 && p.getGiftBagId() == null;
            case "TOPUP" -> p.getPrice() > 0 && p.getAmount() > 0 && p.getDurationDays() == 0 && p.getGiftBagId() == null;
            default -> false;
        }, "invalid");
    }
}
