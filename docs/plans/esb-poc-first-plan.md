# Première étape d'implémentation — `core/mediator`

## Contexte

Le PoC suit la feuille de route en 7 points définie dans `docs/wso2-guide.html` (§12) et le plan A→Z de
`docs/architecture-esb.html`. L'état actuel du repo :

- **Fait** : le runtime Docker (`docker/docker-compose.yml`) démarre WSO2 MI 4.6.0 correctement — c'est la
  phase "Setup Runtime Local" de l'architecture doc.
- **Pas commencé** : `core/mediator`, `core/flow`, `core/capp` et `domain-weather` sont des dossiers vides
  (rien que `.gitkeep` dans `docker/carbonapps`).

Selon la feuille de route du guide, la première brique de code à écrire est `core/mediator` : le
`CustomLoggerMediator` Java, packagé en bundle OSGi. C'est un pré-requis pour tout le reste (les templates
et l'API du domaine l'appelleront), et c'est la première fois qu'on touche à la chaîne Maven/Java du projet.

J'ai vérifié dans le conteneur `esb-poc-mi` que :
- Java/Maven **ne sont pas installés en local** (`java`/`mvn` introuvables sur la machine hôte).
- Le JAR `synapse-core` embarqué dans MI 4.6.0 est exactement en version
  `synapse-core_4.1.0.wso2v48.jar` (`wso2/components/plugins/`) — c'est la dépendance Maven à cibler en
  `provided` pour que `AbstractMediator` compile contre la bonne version.
- La JVM du conteneur est Temurin 25 — largement suffisant pour charger du bytecode compilé en JDK 17 (LTS,
  recommandé pour la toolchain locale plutôt que forcer un JDK 21/25).

## Plan

### 1. Outillage local
Installer un JDK 17 et Maven 3.9+ en local (absents actuellement). Vérifier avec `java -version` et
`mvn -version`.

### 2. Scaffold Maven — `core/mediator/pom.xml`
- `packaging: bundle` (via `org.apache.felix:maven-bundle-plugin`, seul moyen de générer le manifeste OSGi
  attendu dans `dropins/` — cf. guide §6).
- `groupId: com.mycompany.esb`, `artifactId: my-esb-mediator`, `version: 1.0.0`.
- Dépendance `org.apache.synapse:synapse-core:4.1.0.wso2v48`, `scope: provided` (fournie par l'hôte MI au
  runtime, jamais embarquée dans le jar).
- `<repositories>` : ajouter le dépôt Nexus WSO2 (`https://maven.wso2.org/nexus/content/groups/wso2-public/`)
  — `synapse-core` n'est pas sur Maven Central.
- Config `maven-bundle-plugin` : `Bundle-SymbolicName`, `Export-Package: com.mycompany.esb.mediator`,
  `Import-Package: org.apache.synapse.*`.

### 3. Implémentation — `core/mediator/src/main/java/com/mycompany/esb/mediator/CustomLoggerMediator.java`
Reprendre le code de référence du guide (`docs/wso2-guide.html` §6 / `docs/architecture-esb.html`) :
classe `extends AbstractMediator`, méthode `mediate(MessageContext synCtx)` qui lit la propriété
`logMessage`, logue `=== [SOCLE CORE LOG] === <message>`, pose `mediatorProcessed=true`, retourne `true`.

### 4. Build
`mvn clean package` dans `core/mediator/` → produit `target/my-esb-mediator-1.0.0.jar`.

## Vérification

- Le build Maven se termine sans erreur.
- Inspecter le jar généré (`unzip -p target/my-esb-mediator-1.0.0.jar META-INF/MANIFEST.MF`) pour confirmer
  la présence de `Bundle-SymbolicName` et `Export-Package: com.mycompany.esb.mediator` — preuve que c'est un
  bundle OSGi valide.
- Le déploiement réel dans `dropins/` et le test bout-en-bout (`curl /weather` + ligne de log
  `SOCLE CORE LOG`) n'interviennent qu'aux étapes suivantes de la feuille de route (`core/flow`, `core/capp`,
  `domain-weather`, mise à jour de `docker-compose.yml`) — hors scope de cette première étape.

## Hors scope (étapes suivantes de la feuille de route)
1. `core/flow` — templates `Call_API_Template` et `Format_Log_Template`.
2. `core/capp` — packaging du CAR socle.
3. `domain-weather` — API `WeatherAPI`, second CAR.
4. `docker/` — ajout du montage `dropins/` + `Dockerfile` pour figer le jar mediator dans l'image.
5. Vérification bout-en-bout.
