# Étape 3 — `core/flow` (les deux templates Synapse)

## Contexte

Le PoC suit la feuille de route en 7 points de `docs/wso2-guide.html` §12, déjà entamée :

1. Java 21 + Maven local — fait.
2. `core/mediator` — fait : `CustomLoggerMediator` compilé en bundle OSGi
   (`core/mediator/target/my-esb-mediator-1.0.0.jar`), package Java réel `com.sougoumay.esb.mediator`
   (voir `core/mediator/pom.xml` : `Export-Package: com.sougoumay.esb.mediator`).
3. **`core/flow` (cette étape)** — les deux templates Synapse du chapitre 7 :
   `Format_Log_Template` et `Call_API_Template`.
4. `core/capp`, 5. `domain-weather`, 6. `docker/`, 7. vérification bout-en-bout — hors scope, étapes suivantes.

`core/flow`, `core/capp` et `domain-weather` sont actuellement des dossiers vides. D'après le schéma
d'anatomie de requête du chapitre 4 et l'arborescence cible de `docs/architecture-esb.html` (Partie 2),
`core/flow` doit porter :

- **`Format_Log_Template`** : reçoit un paramètre `message`, le pose comme propriété `logMessage`, puis
  invoque le class mediator `CustomLoggerMediator` (celui de `core/mediator`, chargé au runtime via
  `dropins/` — chapitre 9 : le registre Synapse est partagé entre CAR, aucun lien Maven requis).
- **`Call_API_Template`** : reçoit un paramètre `uri`, route dynamiquement un appel HTTP sortant vers cette
  URL, et rend la réponse disponible à l'appelant (exploitable ensuite par `domain-weather`, hors scope ici).

Contrairement à `core/mediator`, ce module ne contient **aucun Java à compiler** : pas de
`maven-bundle-plugin`, pas de dépendance `synapse-core`, pas de dépôt Nexus WSO2 — ces éléments du pom de
`core/mediator` sont spécifiques au besoin OSGi/Java et n'ont pas leur place ici.

## Plan

### 1. Scaffold Maven — `core/flow/pom.xml`

Créer le fichier avec ce contenu :

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
  <modelVersion>4.0.0</modelVersion>

  <groupId>com.sougoumay.esb</groupId>
  <artifactId>my-esb-flow</artifactId>
  <version>1.0.0</version>
  <packaging>pom</packaging>
</project>
```

- `groupId`/`version` alignés sur `core/mediator` (même socle). `artifactId: my-esb-flow` reprend le nom du
  dossier cible de `docs/architecture-esb.html`, même si le dossier physique reste `core/flow` (exactement
  comme `core/mediator` porte l'artifactId `my-esb-mediator`).
- `packaging: pom` : ce module ne produit aucun binaire, il ne fait que porter des fichiers XML source que
  `core/capp` référencera plus tard par chemin de fichier (le plugin CAR, chapitre 8, assemble un dossier de
  ressources déjà prêtes, il ne résout pas une dépendance Maven). Avec `packaging: pom`, `mvn package`
  réussit trivialement sans produire de jar vide et sémantiquement faux.
- Pas de `<repositories>`, `<dependencies>`, propriétés de compilateur, ni `maven-bundle-plugin` : rien de
  tout cela n'est pertinent pour un module qui ne contient que du XML.

### 2. Créer l'arborescence des templates

```
core/flow/
├── pom.xml
└── src/
    └── main/
        └── synapse-config/
            └── templates/
                ├── Call_API_Template.xml
                └── Format_Log_Template.xml
```

`src/main/synapse-config/` est la racine de configuration Synapse utilisée par `docs/architecture-esb.html`
pour `domain-weather` — `core/flow` suit la même convention, avec un sous-dossier `templates/` (convention
WSO2 MI standard : un sous-dossier par type d'artefact). Un fichier par template, nommé d'après son `name`.

### 3. `core/flow/src/main/synapse-config/templates/Call_API_Template.xml`

```xml
<?xml version="1.0" encoding="UTF-8"?>
<template name="Call_API_Template" xmlns="http://ws.apache.org/ns/synapse">
    <parameter name="uri"/>
    <sequence>
        <!-- route dynamiquement l'appel sortant vers l'URL reçue en paramètre -->
        <header name="To" expression="$func:uri"/>
        <call>
            <endpoint>
                <default/>
            </endpoint>
        </call>
    </sequence>
</template>
```

- `$func:uri` est la syntaxe XPath dédiée aux paramètres de template Synapse (distincte de
  `get-property(...)`, qui lirait une propriété globale du message).
- `<header name="To" expression="$func:uri"/>` positionne l'adresse de destination du message courant ;
  `<endpoint><default/></endpoint>` envoie explicitement vers cette adresse — le mécanisme standard pour un
  appel HTTP vers une URL dynamique (pas d'endpoint statique câblé en dur).
- `<call>` (et non `<send>`) est bloquant : l'exécution reprend dans la même séquence avec la réponse comme
  corps du message courant — exactement ce qu'exige le chapitre 4 (`Call_API_Template` puis `respond`
  directement, sans `outSequence` séparée).
- Aucune méthode HTTP n'est fixée en dur : `<call>` relaie la méthode du message entrant (GET pour
  `GET /weather`), donc le template reste générique.

### 4. `core/flow/src/main/synapse-config/templates/Format_Log_Template.xml`

```xml
<?xml version="1.0" encoding="UTF-8"?>
<template name="Format_Log_Template" xmlns="http://ws.apache.org/ns/synapse">
    <parameter name="message"/>
    <sequence>
        <!-- expose le paramètre 'message' sous la propriété lue par CustomLoggerMediator -->
        <property name="logMessage" expression="$func:message"/>
        <class name="com.sougoumay.esb.mediator.CustomLoggerMediator"/>
    </sequence>
</template>
```

- `<property name="logMessage" expression="$func:message"/>` sans `scope` : la portée par défaut est la
  portée "synapse" du `MessageContext`, exactement celle que lit
  `synCtx.getProperty("logMessage")` dans `CustomLoggerMediator.mediate(...)`.
- `<class name="com.sougoumay.esb.mediator.CustomLoggerMediator"/>` : nom de classe pleinement qualifié
  identique au `package` réellement déclaré dans le `.java` de `core/mediator`
  (`com.sougoumay.esb.mediator` — **pas** `com.sougoumay.mediator`, qui n'est que le chemin de fichier
  physique du source, sans incidence puisque Synapse résout par nom de classe compilé, pas par chemin).

### 5. Validation possible à ce stade

Aucune compilation Java ici, donc `mvn` ne valide que la mécanique du `pom.xml`, pas le contenu Synapse :

```bash
cd core/flow
mvn validate   # BUILD SUCCESS attendu — pom.xml syntaxiquement valide
mvn package    # BUILD SUCCESS attendu — trivial, packaging pom ne produit aucun artefact
```

Pour valider que les deux templates XML sont bien formés :

```bash
xmllint --noout core/flow/src/main/synapse-config/templates/Call_API_Template.xml
xmllint --noout core/flow/src/main/synapse-config/templates/Format_Log_Template.xml
```

Code de sortie `0` et aucune sortie attendus (`xmllint` déjà présent sur la machine).

**Hors de portée de cette validation** : que WSO2 MI accepte réellement ces fichiers comme artefacts
`<template>`, que `call-template` les résout, ou que `CustomLoggerMediator` est effectivement invoqué. Cela
nécessite le packaging CAR (`core/capp`) et un déploiement réel — étapes suivantes de la feuille de route.

## Vérification

- `cd core/flow && mvn validate` → `BUILD SUCCESS`.
- `cd core/flow && mvn package` → `BUILD SUCCESS` (aucun artefact généré, attendu pour `packaging: pom`).
- `xmllint --noout` sur les deux fichiers templates ne renvoie aucune erreur.
- Relecture manuelle : `Call_API_Template.xml` référence `uri` via `$func:uri`, aucune URL en dur ;
  `Format_Log_Template.xml` référence `com.sougoumay.esb.mediator.CustomLoggerMediator` (le package réel) et
  pose `logMessage` avant l'appel `<class>`.
- Le déploiement réel dans un CAR et le test bout-en-bout (`curl /weather` + ligne `SOCLE CORE LOG`) n'
  interviennent qu'aux étapes suivantes — hors scope ici.

## Hors scope (étapes suivantes de la feuille de route)

1. `core/capp` — packaging CAR (`my-esb-core.car`) des deux templates via `vscode-car-plugin` et un
   `artifact.xml` référençant `core/flow/src/main/synapse-config/templates/*.xml`.
2. `domain-weather` — API `WeatherAPI` (`/weather`) qui appellera `Format_Log_Template` puis
   `Call_API_Template` via `call-template`/`with-param`, avec la vraie URL Open-Meteo.
3. `docker/` — montage des deux `.car` dans `docker/carbonapps/` et du jar mediator dans `dropins/`.
4. Vérification bout-en-bout (`curl /weather` + ligne de log + réponse météo réelle).
