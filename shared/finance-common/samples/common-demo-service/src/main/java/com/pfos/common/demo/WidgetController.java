package com.pfos.common.demo;

import com.pfos.common.api.ApiResponse;
import com.pfos.common.error.ApplicationException;
import com.pfos.common.error.CommonErrorCode;
import com.pfos.common.id.OwnerId;
import com.pfos.common.id.PathIds;
import com.pfos.common.id.PrefixedUlid;
import com.pfos.common.idempotency.Idempotent;
import com.pfos.common.logging.LogSafe;
import com.pfos.common.masking.Sensitive;
import com.pfos.common.money.Money;
import com.pfos.common.security.CurrentOwner;
import com.pfos.common.web.ApiResponses;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.Currency;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1")
public class WidgetController {

    private static final Logger log = LoggerFactory.getLogger(WidgetController.class);

    private final ApiResponses apiResponses;
    private final JdbcTemplate jdbc;
    private final LogSafe logSafe;

    public WidgetController(ApiResponses apiResponses, JdbcTemplate jdbc, LogSafe logSafe) {
        this.apiResponses = apiResponses;
        this.jdbc = jdbc;
        this.logSafe = logSafe;
    }

    @PostMapping("/widgets")
    @Idempotent
    @Transactional
    public ResponseEntity<ApiResponse<WidgetView>> createWidget(
            @CurrentOwner OwnerId ownerId,
            @Valid @RequestBody CreateWidgetRequest request) {
        log.info("Creating widget payload={}", logSafe.json(request));
        String id = PrefixedUlid.generate("wdg");
        jdbc.update(
                "INSERT INTO demo_widget (id, owner_id, name, amount_minor, currency) VALUES (?, ?, ?, ?, ?)",
                id, ownerId.value(), request.name(), request.price().amountMinor(),
                request.price().currency().getCurrencyCode());

        if ("fail-422".equals(request.name())) {
            throw new ApplicationException(CommonErrorCode.CURRENCY_MISMATCH, "Simulated 422 business failure");
        }
        if ("fail-500".equals(request.name())) {
            throw new IllegalStateException("Simulated 500 secret-db-error");
        }

        WidgetView view = new WidgetView(id, request.name(), request.price(), 0L);
        return apiResponses.created(view, URI.create("/v1/widgets/" + id));
    }

    @GetMapping("/widgets/{id}")
    public ApiResponse<WidgetView> getWidget(
            @CurrentOwner OwnerId ownerId,
            @PathVariable String id) {
        PathIds.require("wdg", id);
        List<WidgetView> rows = jdbc.query(
                "SELECT id, name, amount_minor, currency, version FROM demo_widget WHERE id = ? AND owner_id = ?",
                (rs, i) -> new WidgetView(
                        rs.getString("id"),
                        rs.getString("name"),
                        Money.ofMinor(rs.getLong("amount_minor"), Currency.getInstance(rs.getString("currency"))),
                        rs.getLong("version")),
                id, ownerId.value());
        if (rows.isEmpty()) {
            throw new ApplicationException(CommonErrorCode.RESOURCE_NOT_FOUND);
        }
        return apiResponses.ok(rows.getFirst());
    }

    @PatchMapping("/widgets/{id}")
    @Transactional
    public ApiResponse<WidgetView> renameWidget(
            @CurrentOwner OwnerId ownerId,
            @PathVariable String id,
            @Valid @RequestBody RenameWidgetRequest request) {
        PathIds.require("wdg", id);
        int updated = jdbc.update(
                "UPDATE demo_widget SET name = ?, version = version + 1 WHERE id = ? AND owner_id = ?",
                request.name(), id, ownerId.value());
        if (updated == 0) {
            throw new ApplicationException(CommonErrorCode.RESOURCE_NOT_FOUND);
        }
        return getWidget(ownerId, id);
    }

    @GetMapping("/boom")
    public ApiResponse<Void> boom() {
        throw new IllegalStateException("SELECT * FROM secret_table failed");
    }

    @GetMapping("/boom-secret")
    public ApiResponse<Void> boomSecret() {
        IllegalStateException ex = new IllegalStateException(
                "Failure calling Bearer eyJaaaa.bbbb.cccc for 4111 1111 1111 1111");
        log.error("Simulated downstream error", ex);
        throw ex;
    }

    @PostMapping("/widgets/slow")
    @Idempotent
    @Transactional
    public ResponseEntity<ApiResponse<WidgetView>> createSlowWidget(
            @CurrentOwner OwnerId ownerId,
            @Valid @RequestBody CreateWidgetRequest request) throws InterruptedException {
        Thread.sleep(1000L);
        return createWidget(ownerId, request);
    }

    @GetMapping("/public/owner-required")
    public ApiResponse<String> publicOwnerRequired(@CurrentOwner OwnerId ownerId) {
        return apiResponses.ok(ownerId.value());
    }

    @GetMapping("/public/owner-optional")
    public ApiResponse<String> publicOwnerOptional(@CurrentOwner(required = false) OwnerId ownerId) {
        return apiResponses.ok(ownerId.value());
    }

    public record CreateWidgetRequest(
            @NotBlank String name,
            @NotNull Money price,
            @Sensitive(kind = Sensitive.Kind.ACCOUNT_NUMBER) String secretAccount) {
    }

    public record RenameWidgetRequest(@NotBlank String name) {
    }

    public record WidgetView(String id, String name, Money price, long version) {
    }
}
