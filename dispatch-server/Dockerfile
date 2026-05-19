FROM maven:3.9-amazoncorretto-17 AS builder
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline
COPY src ./src
RUN mvn clean package -DskipTests

FROM amazoncorretto:17-alpine
WORKDIR /app
COPY --from=builder /app/target/dispatch-server-1.0.0.jar app.jar
EXPOSE 8080 9000
ENTRYPOINT ["java", "-jar", "app.jar"]
