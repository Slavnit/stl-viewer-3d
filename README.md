# STL Viewer 3D — Android (v1.1.0)

Station mobile Android native (Kotlin, Jetpack Compose, OpenGL ES) conçue pour visualiser, inspecter et préparer des modèles 3D **`.stl`**, **`.3mf`**, **`.obj`** et archives **`.zip`**.

## Nouveautés de la version 1.1.0

- **Multi-formats & Archives `.zip`** : ouverture directe des fichiers **STL** (binaires & ASCII en streaming avec barre de progression en `%`), **3MF**, **OBJ** et des packs **ZIP** multi-pièces (sélecteur de pièces intégré).
- **Bibliothèque & Scanneur local** :
  - **Historique récent avec miniatures 3D** générées automatiquement
  - **Scanneur de fichiers 3D intégré** avec connexion de dossier persistant (*ex : Téléchargements*) + barre de recherche instantanée
  - Raccourci direct vers **Files by Google** et compatibilité complète avec *« Ouvrir avec »*
- **Outils CAO & Impression 3D** :
  - **Coupe transversale interactive (*Section Plane* X / Y / Z)** en temps réel
  - **Règle de mesure 3D point-à-point** au doigt par *raycasting* (`Distance mm` + `ΔX / ΔY / ΔZ`)
  - **Diagnostic du maillage (*Mesh Doctor*)** : vérification d'étanchéité (*Watertight / Manifold*)
  - **Détection visuelle des surplombs (> 45°)** nécessitant des supports d'impression
  - **Calculateur Filament / Résine** : poids en grammes, longueur en mètres (Ø 1,75 mm) et coût matière selon le matériau (`PLA`, `PETG`, `ABS`, `TPU`, `Résine SLA`) et le `%` de remplissage
- **Rendu Studio, Navigation & Partage** :
  - **Cube d'orientation 3D interactif (*ViewCube*)** synchronisé en temps réel
  - **Projection Orthographique CAO / Perspective** et **Rotation automatique 360° (*Turntable*)**
  - **7 modes de rendu** : *Plein*, *Arêtes*, *Fil de fer*, *Rayons X*, *Métal brossé*, *Argile*, *Surplombs >45°*
  - **Capture d'écran HD annotée** avec cartouche technique (`Dimensions`, `Triangles`, `Volume`, `Mesure A–B`) et partage instantané

## Installation directe sur Android

Téléchargez **`STL-Viewer-3D-v1.1.0.apk`** depuis l'onglet [**Releases**](../../releases) sur votre téléphone Android (Android 8.0 / API 26+).
