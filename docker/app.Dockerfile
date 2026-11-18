FROM eclipse-temurin:21-jre

ARG MODULE
COPY ${MODULE}/build/libs/${MODULE}-*.jar /app/app.jar

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
