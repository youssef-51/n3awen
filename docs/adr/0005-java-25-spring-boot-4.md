# ADR 0005 — Java 25 et Spring Boot 4.1

**Statut :** accepté (décembre 2026)

## Contexte
Le squelette initial utilisait Spring Boot 3.3 et Java 21. Toute la génération Spring Boot 3.x n'a plus de support open source depuis le 30 juin 2026 (dernière version : 3.5.16).

## Décision
- **Java 25**, la LTS actuelle (Temurin : support au moins jusqu'en 2033).
- **Spring Boot 4.1.x** (support open source jusqu'en juillet 2027), plutôt que 4.2.0, sortie le 19 novembre 2026 et encore trop récente pour l'écosystème (Spring Cloud, springdoc…).
- api-gateway (optionnelle) : Spring Cloud 2025.1.x, Gateway 5 (`spring-cloud-starter-gateway-server-webflux`).

## Conséquences
- Starters renommés et starters de test par technologie (voir README, section Versions).
- Jackson 3 : nouveau package `tools.jackson` ; les annotations ne changent pas.
- Testcontainers 2 : modules `testcontainers-*`.
- ArchUnit utilisé en mode « core » avec des `@Test` JUnit classiques, pour ne pas dépendre de la version de JUnit (Spring Boot 4 utilise JUnit 6).
- Images Docker `eclipse-temurin:25` et `java-version: '25'` dans la CI.
