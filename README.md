# Face Fusion pour Android

Échange de visage sur photo et vidéo, entièrement sur le téléphone (ONNX Runtime, aucun serveur). Pipeline inspiré de [FaceFusion](https://github.com/facefusion/facefusion) : détection YOLOFace, reconnaissance ArcFace, échange inswapper_128, amélioration GFPGAN en option.

## Installer

Télécharge `app-debug.apk` dans l'onglet Releases, puis installe-le (autoriser les sources inconnues). Au premier lancement, l'app télécharge les modèles (environ 740 Mo, une seule fois) depuis les releases de `facefusion-assets`. Android 10 ou plus.

## Fonctions

- Choix du visage source parmi ceux de la photo, mélange de plusieurs visages possible
- Choix des visages cibles (tous ou sélection, reconnus sur toute la vidéo)
- Réglages : amélioration du visage, couleurs, opacité, flou et marges du masque, sensibilité, résolution et débit vidéo, threads
- Résultats enregistrés dans la galerie (Images/FaceFusion, Films/FaceFusion)

## Compiler

```bash
./gradlew assembleDebug
```

Il faut le SDK Android (compileSdk 36) et un JDK 17+. Crée `local.properties` avec `sdk.dir=/chemin/vers/sdk`.

## Limites

La vidéo est lente sur téléphone (plusieurs minutes pour quelques secondes de clip). Les images sont traitées une par une, sans suivi entre images.

## Licences et usage

Le code de ce dépôt est sous licence MIT. Les modèles ne sont pas inclus et gardent leurs licences propres. `app/src/main/assets/emap.bin` est une matrice extraite du modèle inswapper_128 d'InsightFace, réservé à un usage non commercial. N'utilise cette app qu'avec le consentement des personnes dont le visage est utilisé.
