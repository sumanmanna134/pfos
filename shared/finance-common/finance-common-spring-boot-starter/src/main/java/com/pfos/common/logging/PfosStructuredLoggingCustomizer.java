package com.pfos.common.logging;

import com.pfos.common.masking.SensitiveDataMasker;
import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;

public class PfosStructuredLoggingCustomizer implements StructuredLoggingJsonMembersCustomizer<Object> {
    private final SensitiveDataMasker masker;

    public PfosStructuredLoggingCustomizer() {
        this(new SensitiveDataMasker());
    }

    public PfosStructuredLoggingCustomizer(SensitiveDataMasker masker) {
        this.masker = masker;
    }

    @Override
    public void customize(JsonWriter.Members<Object> members) {
        members.applyingValueProcessor(
            JsonWriter.ValueProcessor.of(String.class, masker::maskText)
                .whenHasPath(path->{
                    String name = path.toUnescapedString();
                    return "message".equals(name)
                        || "error.message".equals(name)
                        || "error.stack_trace".equals(name)
                        || name.endsWith(".message");
                })
        );


    }
}
