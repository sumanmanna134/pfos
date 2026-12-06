package com.pfos.common.jackson;

import com.nimbusds.jose.shaded.gson.JsonDeserializationContext;
import com.nimbusds.jose.shaded.gson.JsonDeserializer;
import com.nimbusds.jose.shaded.gson.JsonElement;
import com.nimbusds.jose.shaded.gson.JsonParseException;
import com.pfos.common.money.InvalidMoneyException;
import com.pfos.common.money.Money;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ValueDeserializer;

import java.lang.reflect.Type;
import java.util.Currency;
import java.util.Set;

public class MoneyDeserializer extends ValueDeserializer<Money> {

    public final Set<String> allowedCurrencies;

    public MoneyDeserializer(Set<String> allowedCurrencies){
        this.allowedCurrencies = Set.copyOf(allowedCurrencies);

    }

    @Override
    public Money deserialize(JsonParser p, DeserializationContext ctxt) throws JacksonException {
        JsonNode node = ctxt.readTree(p);
        if(node==null || !node.isObject()){
            throw new InvalidMoneyException("amount", "AMOUNT_NOT_A_STRING", "Money must be an object with amount and currency");
        }
        JsonNode amountNode = node.get("amount");
        if(amountNode==null || amountNode.isNull()){
            throw new InvalidMoneyException("amount", "AMOUNT_NOT_A_NUMBER", "Monetary amount is required");
        }

        // 3. Enforce that "amount" is a JSON STRING ("100.50"), rejecting raw JSON numbers (100.50)
        //    so IEEE-754 floating-point precision loss never enters the system
        if(amountNode.asToken() != JsonToken.VALUE_STRING){
            throw new InvalidMoneyException("amount", "AMOUNT_NOT_A_STRING", "Monetary amount must be a JSON string");
        }

        JsonNode currencyNode = node.get("currency");
        if (currencyNode == null || !currencyNode.isString()) {
            throw new InvalidMoneyException("currency", "CURRENCY_NOT_SUPPORTED", "Currency code string is required");
        }
        String code = currencyNode.stringValue().trim();
        Currency currency;
        try{
            currency = Currency.getInstance(code);

        }catch (IllegalArgumentException ex){
            throw new InvalidMoneyException("currency", "CURRENCY_NOT_SUPPORTED", "Unsupported currency: " + code);
        }
        // check not listed currencies
        if(!allowedCurrencies.isEmpty() && !allowedCurrencies.contains(currency.getCurrencyCode())){
            throw new InvalidMoneyException("currency", "CURRENCY_NOT_SUPPORTED", "Currency not enabled: " + code);
        }

        return Money.fromExactString(amountNode.stringValue(), currency);
    }
}
