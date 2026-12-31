# Salleux tracker

Application Android de suivi de musculation (Kotlin, Jetpack Compose, Room).

## Travailler depuis un autre PC

1. Installer [Android Studio](https://developer.android.com/studio), dans une version au moins aussi récente que celle du PC d'origine.
2. **File > New > Project from Version Control**, avec l'adresse de ce dépôt. Android Studio télécharge le reste.
3. Copier `salleux.keystore` à la racine du projet, à côté de ce fichier.

### La clé `salleux.keystore`

Elle signe l'app. Sans elle, la compilation et les tests marchent, mais pas la création de l'APK.

- **Elle n'est pas dans Git et ne doit jamais y être** : le dépôt est public, et avec elle n'importe qui pourrait signer une fausse mise à jour.
- **En garder une copie hors du PC** (clé USB, gestionnaire de mots de passe, Drive personnel).
- **Ne pas en créer une autre** : le téléphone refuserait la mise à jour, et la connexion Google ne reconnaîtrait plus l'app.
- Si Android Studio propose de désinstaller l'app pour installer la nouvelle, **refuser** : les séances du téléphone seraient effacées. C'est que la clé n'est pas la bonne.

Empreinte SHA-256 de la bonne clé :
`FA:CF:18:E8:92:F8:DF:3E:9C:03:E3:72:D5:14:C0:C4:55:EC:3D:B1:63:AA:C8:44:3C:04:FD:16:75:B3:11:0B`

Pour vérifier (mot de passe : `android`) : `keytool -list -keystore salleux.keystore`

## À chaque fois

1. **Avant de commencer** : `git pull`
2. Modifier, puis lancer les tests : `./gradlew testDebugUnitTest`
3. **Avant de changer de PC** : commit, puis `git push`

L'APK optimisé se crée avec `./gradlew assembleRelease`, dans `app/build/outputs/apk/release/`.
