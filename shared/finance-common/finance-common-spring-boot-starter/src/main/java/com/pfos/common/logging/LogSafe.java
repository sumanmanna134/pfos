package com.pfos.common.logging;

import com.pfos.common.masking.Sensitive;
import com.pfos.common.masking.SensitiveDataMasker;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.BeanPropertyWriter;
import tools.jackson.databind.ser.ValueSerializerModifier;

import java.util.List;

public final class LogSafe {
    private final JsonMapper safeMapper;
    public LogSafe(SensitiveDataMasker masker){
        SimpleModule module = new SimpleModule("pfos-log-safe");
        module.setSerializerModifier(new ValueSerializerModifier() {
            @Override
            public List<BeanPropertyWriter> changeProperties(
                SerializationConfig config, BeanDescription.Supplier beanDesc, List<BeanPropertyWriter> beanProperties) {
                for(BeanPropertyWriter writer: beanProperties){
                    Sensitive sensitive = writer.getAnnotation(Sensitive.class);
                    if(sensitive!=null){
                        writer.assignSerializer(new MaskingStringSerializer(masker, sensitive.kind()));
                    }
                }
                return beanProperties;
            }
        });
        this.safeMapper = JsonMapper.builder().addModule(module).build();

    }

    public String json(Object value){
        try{
            return safeMapper.writeValueAsString(value);
        }catch (JacksonException ex){
            return "\"<unserializable>\"";
        }
    }

    private static final class MaskingStringSerializer extends ValueSerializer<Object>{
        private final SensitiveDataMasker masker;
        private final Sensitive.Kind kind;

        private MaskingStringSerializer(SensitiveDataMasker masker, Sensitive.Kind kind) {
            this.masker = masker;
            this.kind = kind;
        }

        @Override
        public ValueSerializer<?> createContextual(SerializationContext ctxt, BeanProperty property) {
            return this;
        }

        @Override
        public void serialize(Object value, JsonGenerator gen, SerializationContext ctxt) throws JacksonException {
            if(value==null){
                gen.writeNull();
            }else {
                gen.writeString(masker.mask(String.valueOf(value), kind));
            }
        }
    }


}
