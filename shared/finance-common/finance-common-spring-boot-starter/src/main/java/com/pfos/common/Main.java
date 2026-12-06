package com.pfos.common;

import com.pfos.common.jackson.MoneyDeserializer;
import com.pfos.common.jackson.MoneySerializer;
import com.pfos.common.money.Money;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.Set;

public class Main {
    static void main() {
        SimpleModule moneyModule = new SimpleModule();
        moneyModule.addSerializer(Money.class, new MoneySerializer());
        moneyModule.addDeserializer(Money.class, new MoneyDeserializer(Set.of("USD", "INR")));
        ObjectMapper objectMapper = JsonMapper.builder()
            .addModule(moneyModule)
            .build();

        Money usdMoney = new Money(12550L, Currency.getInstance("USD"));
        Money inrMoney = new Money(99900L, Currency.getInstance("INR"));

        String usdMoneySerialized = objectMapper.writeValueAsString(usdMoney);
        Money deserializedINR = objectMapper.readValue(usdMoneySerialized, Money.class);
        System.out.println(deserializedINR);
//        System.out.println(deserializedINR);
        System.out.println("USD JSON:  " + objectMapper.writeValueAsString(usdMoney));
//        System.out.println("INR JSON:  " + objectMapper.writeValueAsString(inrMoney));





    }
}
