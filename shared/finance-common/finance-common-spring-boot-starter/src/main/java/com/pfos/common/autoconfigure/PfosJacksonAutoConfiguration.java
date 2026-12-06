package com.pfos.common.autoconfigure;

import com.pfos.common.jackson.MoneyDeserializer;
import com.pfos.common.jackson.MoneySerializer;
import com.pfos.common.money.Money;
import java.util.Set;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.module.SimpleModule;

@AutoConfiguration(after = PfosCommonPropertiesAutoConfiguration.class)
@ConditionalOnClass(ObjectMapper.class)
public class PfosJacksonAutoConfiguration {

    @Bean
    public JsonMapperBuilderCustomizer pfosJsonMapperCustomizer(PfosCommonProperties properties) {
        return builder -> {
            SimpleModule moneyModule = new SimpleModule("pfos-money");
            moneyModule.addSerializer(Money.class, new MoneySerializer());
            moneyModule.addDeserializer(Money.class, new MoneyDeserializer(Set.copyOf(properties.getMoney().getCurrencies())));
            builder.addModule(moneyModule);
            builder.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        };
    }
}
