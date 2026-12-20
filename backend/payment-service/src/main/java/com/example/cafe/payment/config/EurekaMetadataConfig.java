package com.example.cafe.payment.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.netflix.eureka.EurekaInstanceConfigBean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EurekaMetadataConfig {

    private final ObjectProvider<EurekaInstanceConfigBean> instanceConfigProvider;
    private final int appTier;
    private final String explicitFeatures;

    public EurekaMetadataConfig(ObjectProvider<EurekaInstanceConfigBean> instanceConfigProvider,
                                @Value("${app.tier:1}") int appTier,
                                @Value("${PAYMENT_FEATURES:}") String explicitFeatures) {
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
        if (tier >= 2) {
            return "payments,refunds,shifts";
        }
        return "payments";
    }
}
