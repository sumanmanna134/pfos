package com.pfos.common.jackson;

import com.pfos.common.money.Money;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;

public class MoneySerializer extends ValueSerializer<Money> {
    @Override
    public void serialize(Money value, JsonGenerator gen, SerializationContext ctxt) throws JacksonException {
        if(value==null){
            gen.writeNull();
            return;
        }

        gen.writeStartObject();
        gen.writeStringProperty("amount", value.toAmountString());
        gen.writeStringProperty("currency", value.currency().getCurrencyCode());
        gen.writeEndObject();

    }
}
