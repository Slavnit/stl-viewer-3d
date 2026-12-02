# STL Viewer 3D — Android

Application Android native légère, fluide et moderne permettant de visualiser des fichiers **`.stl`** (**Binaires** et **ASCII**) en 3D avec accélération matérielle **OpenGL ES**.

## Fonctionnalités principales

- **Prise en charge complète du format STL** : lecture rapide des fichiers STL **binaires** et **ASCII** (avec recalcul automatique des normales manquantes et détection fiable même lorsque l'en-tête binaire commence par `solid`).
- **Navigation 3D tactile fluide (sans blocage de cardan)** :
  - **1 doigt** : rotation orbitale à 360° autour du modèle
  - **2 doigts (pincement)** : zoom avant / arrière progressif
  - **2 doigts (glissement)** : déplacement latéral (*pan*) fidèle à l'écran
  - **Double-tap** : recentrage fluide vers la vue isométrique
- **Vues CAO prédéfinies animées** : **Iso**, **Face**, **Dessus**, **Droite**, **Gauche**, **Arrière**, **Dessous** + bouton **Recentrer**.
- **Modes d'affichage Studio Sombre** :
  - **Plein** (éclairage studio 3 points Blinn-Phong)
  - **Arêtes** (ombrage + maillage filaire anticrénelé)
  - **Fil de fer** (*Wireframe*)
  - Grille du plateau avec axes **X / Y / Z** colorés et 5 teintes de matériaux
- **Ouverture simplifiée sur Android** :
  - Bouton **« Ouvrir STL »** intégré
  - Intégration système **« Ouvrir avec »** et **« Partager vers STL Viewer 3D »** depuis l'explorateur de fichiers, les Téléchargements, Google Drive ou Gmail
  - **2 modèles 3D de démonstration intégrés** (*Pièce mécanique* et *Nœud torique 3D*) pour tester l'application dès l'installation
- **Inspection géométrique** : dimensions `X × Y × Z` en mm, nombre de triangles et estimation du volume en `cm³` / `mm³`.

## Installation directe sur Android

Téléchargez le fichier **`STL-Viewer-3D-v1.0.0.apk`** depuis l'onglet [**Releases**](../../releases) directement sur votre téléphone Android puis ouvrez-le pour installer l'application (Android 8.0 / API 26 ou supérieur).

## Compilation depuis le code source

Prérequis : **JDK 17+** et **Android SDK (API 35)** (ou ouvrez simplement le dossier dans **Android Studio**).

```bash
# Lancer les tests unitaires (parseur STL Binaire/ASCII + caméra 3D)
./gradlew testDebugUnitTest

# Générer l'APK Release prêt à installer
./gradlew assembleRelease
```

L'APK compilé est généré dans `app/build/outputs/apk/release/app-release.apk`.

## Architecture du projet

- `app/src/main/java/com/stlviewer3d/app/parser/StlParser.kt` — Parseur STL Binaire & ASCII haute performance
- `app/src/main/java/com/stlviewer3d/app/renderer/CameraController.kt` — Caméra orbitale Z-up avec transitions animées
- `app/src/main/java/com/stlviewer3d/app/renderer/StlGlRenderer.kt` — Moteur OpenGL ES 2.0 (VBO, shaders d'éclairage studio & arêtes barycentriques)
- `app/src/main/java/com/stlviewer3d/app/renderer/StlSurfaceView.kt` — Gestionnaire tactile multipoint (rotation, pincement, pan, double-tap, MSAA 4x)
- `app/src/main/java/com/stlviewer3d/app/ui/` — Interface Jetpack Compose Material 3 en thème sombre
