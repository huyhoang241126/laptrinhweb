package com.example.cafe.order.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.netflix.eureka.EurekaInstanceConfigBean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

@Configuration
public class EurekaMetadataConfig {

    private final ObjectProvider<EurekaInstanceConfigBean> instanceConfigProvider;
    private final int appTier;
    private final String explicitFeatures;

    public EurekaMetadataConfig(ObjectProvider<EurekaInstanceConfigBean> instanceConfigProvider,
                                @Value("${app.tier:1}") int appTier,
                                @Value("${ORDER_FEATURES:}") String explicitFeatures) {
        this.instanceConfigProvider = instanceConfigProvider;
        this.appTier = appTier;
        this.explicitFeatures = explicitFeatures;
    }

    @PostConstruct
    void configureMetadata() {
        EurekaInstanceConfigBean config = instanceConfigProvider.getIfAvailable();
        if (config == null) {
            return;
        }
        String features = (explicitFeatures != null && !explicitFeatures.isBlank())
                ? explicitFeatures.trim()
                : featuresForTier(appTier);
        config.getMetadataMap().put("features", features);
    }

    public static String featuresForTier(int tier) {
        List<String> list = new ArrayList<>();
        list.add("kds");
        if (tier >= 2) {
            list.add("delivery");
        }
        if (tier >= 3) {
            list.add("groupOrder");
        }
        return String.join(",", list);
    }
}
