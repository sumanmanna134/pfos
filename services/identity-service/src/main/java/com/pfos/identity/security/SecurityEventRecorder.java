package com.pfos.identity.security;

import com.pfos.common.id.PrefixedUlid;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.sql.Types;
import java.util.Base64;


// This class is an audit logger for security-sensitive actions (logins, password resets, failed MFA checks, token revocations)
@Component
public class SecurityEventRecorder {
    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final String INSERT_SQL = """
            INSERT INTO identity.security_event
                (id, user_id, type, result, reason_code, ip_hash, user_agent_hash)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;
    private final JdbcTemplate jdbcTemplate;
    private final IdentitySecurityProperties properties;


    public SecurityEventRecorder(JdbcTemplate jdbcTemplate, IdentitySecurityProperties properties) {
        this.jdbcTemplate = jdbcTemplate;
        this.properties = properties;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String record(SecurityEventCommand command){
        String eventId = PrefixedUlid.generate("evt");
        byte[] pepper =decodePepper(properties.requirePiiPepper());
        byte[] ipHash =hmacOrNull(pepper, command.clientIp());
        byte[] userAgentHash = hmacOrNull(pepper, command.userAgent());
        jdbcTemplate.update(
            INSERT_SQL,
            new SqlParameterValue(Types.VARCHAR, eventId),
            new SqlParameterValue(Types.VARCHAR, blankToNull(command.userId())),
            new SqlParameterValue(Types.VARCHAR, command.type().name()),
            new SqlParameterValue(Types.VARCHAR, command.result().name()),
            new SqlParameterValue(Types.VARCHAR, blankToNull(command.reasonCode())),
            new SqlParameterValue(Types.VARBINARY, ipHash),
            new SqlParameterValue(Types.VARBINARY, userAgentHash)

        );
        return eventId;

    }

    private static byte[] decodePepper(String rawPepper){
        try{
            return Base64.getUrlDecoder().decode(rawPepper.trim());

        }catch (IllegalArgumentException ex){
            // this the fallback to UTF-8 bytes if non base64 test pepper is supplied
            return rawPepper.trim().getBytes(StandardCharsets.UTF_8);
        }
    }

    private static byte[] hmacOrNull(byte[] keyBytes, String value){
        String normalized =blankToNull(value);
        if(normalized==null){
            return null;
        }
        try{
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(keyBytes, HMAC_SHA256));
            return  mac.doFinal(normalized.getBytes(StandardCharsets.UTF_8));

        }catch (GeneralSecurityException ex){
            throw  new IllegalStateException("Unable to compute HMAC-SHA256 PII digest", ex);
        }
    }

    private static String blankToNull(String val){
        if(val==null || val.isBlank()){
            return null;

        }
        return val.trim();
    }
}
