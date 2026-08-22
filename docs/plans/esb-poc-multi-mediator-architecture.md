# Architecture multi-mediator — évolution future de `core/mediator`

## Contexte

`core/mediator` démarre avec un seul mediator simple, `CustomLoggerMediator` (cf.
`docs/plans/esb-poc-first-plan.md`). Les besoins identifiés pour la suite dépassent le simple logging :
connexion AWS (S3, CloudWatch), dépôt de fichiers dans MinIO, envoi de logs vers Grafana, déclenchement
d'orchestrateurs externes.

Question posée : faut-il rester en Java pur (class mediator) ou migrer vers un Spring mediator
(`<spring bean="..." src="beans.xml"/>`) pour gérer cette complexité croissante ?

**Décision : rester en Java pur.** Un class mediator est une classe Java normale instanciée par Synapse —
rien n'empêche d'y construire des clients AWS SDK, MinIO ou HTTP. Spring n'apporterait aucun bénéfice réel
ici (pas de couche web, pas de graphe de beans complexe) et ajouterait un coût certain : Spring doit
lui-même être résolu comme bundle OSGi dans le conteneur WSO2 MI, ce qui multiplie les risques de conflits
de classloading. Le vrai défi de la complexité à venir n'est pas l'injection de dépendances, c'est le
**packaging OSGi** des SDK externes — un problème identique avec ou sans Spring.

## Principes directeurs

- **Un mediator = une responsabilité.** Une classe Java par intégration externe, pas une classe fourre-tout.
- **Cycle de vie explicite.** Implémenter `org.apache.synapse.core.ManagedLifecycle` (`init(SynapseEnvironment)`
  / `destroy()`) pour créer les clients coûteux (SDK clients, HTTP clients) une seule fois au chargement du
  mediator, et non à chaque message — évite de recréer un `S3Client` par requête.
- **Configuration externalisée.** Paramètres (bucket, région, endpoint MinIO, URL Grafana...) passés via
  `<property>` dans le flow Synapse XML, lus dans `mediate()` via `synCtx.getProperty(...)` — jamais codés
  en dur dans la classe Java.
- **Pas de framework DI.** Composition manuelle via des classes utilitaires partagées (factories de
  clients, helpers de config), organisées par package.

## Structure de package proposée

```
com.mycompany.esb.mediator
├── logging/         CustomLoggerMediator (existant)
├── storage/         S3UploadMediator, MinioUploadMediator
├── observability/   CloudWatchLogMediator, GrafanaLogMediator
├── orchestration/   OrchestratorTriggerMediator
└── common/          clients/factories partagés, helpers de config
```

## Packaging OSGi — le vrai point d'attention

- Chaque nouvelle dépendance externe (AWS SDK v2, client MinIO, client HTTP pour Grafana) doit être
  embarquée dans le bundle : soit via `Embed-Dependency` du `maven-bundle-plugin`, soit en pré-assemblant
  un uber-jar avec `maven-shade-plugin` puis en le wrappant en bundle OSGi.
- Risque de conflits de classloading avec les bundles déjà présents dans WSO2 MI (ex: `httpclient`,
  `jackson`) — à tester dès l'ajout de la première dépendance externe (probablement le SDK AWS/S3).
- Ne pas ajouter Spring comme dépendance : coût de résolution OSGi supplémentaire pour un bénéfice nul ici.

## Roadmap indicative (à affiner au fur et à mesure)

1. **Fait / en cours** — `CustomLoggerMediator` (logging simple), scaffold `core/mediator` —
   cf. `docs/plans/esb-poc-first-plan.md`.
2. **Suivant probable** — `S3UploadMediator` ou `MinioUploadMediator` (dépôt de fichiers) : premier test
   réel d'embarquement d'un SDK externe dans le bundle OSGi.
3. **Puis** — `CloudWatchLogMediator` / `GrafanaLogMediator` (observabilité).
4. **Puis** — `OrchestratorTriggerMediator` (déclenchement d'orchestrateurs externes).

Chaque nouveau mediator fera l'objet d'un plan dédié dans `docs/plans/`, suivant le même format que
`esb-poc-first-plan.md` (Contexte / Plan / Vérification).

## Hors scope de ce document

- Choix concret du SDK/orchestrateur (AWS Step Functions vs Airflow vs autre) — à trancher au moment de
  l'implémentation de `OrchestratorTriggerMediator`.
- Détails d'authentification AWS (IAM role vs clés statiques) — à trancher selon l'environnement cible
  (Docker local vs cloud réel).
