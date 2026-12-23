FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY cafe-events/pom.xml cafe-events/pom.xml
COPY cafe-common/pom.xml cafe-common/pom.xml
COPY eureka-server/pom.xml eureka-server/pom.xml
COPY api-gateway/pom.xml api-gateway/pom.xml
COPY user-service/pom.xml user-service/pom.xml
COPY product-service/pom.xml product-service/pom.xml
COPY store-service/pom.xml store-service/pom.xml
COPY order-service/pom.xml order-service/pom.xml
COPY payment-service/pom.xml payment-service/pom.xml
COPY recommendation-service/pom.xml recommendation-service/pom.xml
COPY notification-service/pom.xml notification-service/pom.xml
COPY report-service/pom.xml report-service/pom.xml
COPY inventory-service/pom.xml inventory-service/pom.xml
COPY marketing-service/pom.xml marketing-service/pom.xml

RUN mvn -B -pl inventory-service -am dependency:go-offline
COPY cafe-events/src cafe-events/src
COPY cafe-common/src cafe-common/src
COPY inventory-service/src inventory-service/src
RUN mvn -B -pl inventory-service -am package -DskipTests

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/inventory-service/target/*.jar app.jar
EXPOSE 8817
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
