# Mes Chaînes TV

App Fire TV / Android TV pour regarder les chaînes publiques des listes [iptv-org](https://github.com/iptv-org/iptv), avec des catégories : Algérie, Maroc, France, Canada, beIN Sports, Foot, Combat / MMA, Tout le sport.

![Écran principal](docs/ecran-principal.png)

## Installer sur le Fire TV Stick

1. **Paramètres > Mon Fire TV > À propos** : clique 7 fois sur le nom de l'appareil pour activer le mode développeur.
2. Installe l'app **Downloader** depuis la recherche du Fire TV.
3. **Paramètres > Mon Fire TV > Options pour les développeurs > Installer des applications inconnues** : active **Downloader**.
4. Dans Downloader, tape ce lien puis **Installer** :

   ```
   https://github.com/Amez001/mes-chaines-tv/raw/main/apk/MesChainesTV.apk
   ```

## Utilisation à la télécommande

- **Gauche** : catégories. **Droite** : chaînes. **OK** : regarder.
- Pendant la lecture : **▲ ▼** changer de chaîne, **OK** infos, **Retour** revenir à la liste.

Les listes sont chargées en direct depuis iptv-org à chaque ouverture. Ce sont des flux publics : certaines chaînes peuvent être coupées ou géo-bloquées.

## Compiler

Android SDK 35, puis `gradle assembleRelease` (signature via un `keystore.properties` non versionné).

---

# Mon Accueil

Écran d'accueil léger pour le Fire TV (module `accueil/`) : heure, météo de Toronto, heures de prière, tes apps (Mes Chaînes TV, Netflix, YouTube, Prime Video) et les matchs de tes équipes + UFC.

![Mon Accueil](docs/ecran-accueil.png)

Fire OS ne permet pas de changer l'écran d'accueil : le service d'accessibilité `HomeRedirectService` voit le menu Amazon s'ouvrir et affiche Mon Accueil par-dessus. À activer une fois depuis un PC :

```
adb install -r apk/MonAccueil.apk
adb shell settings put secure enabled_accessibility_services com.meschaines.accueil/com.meschaines.accueil.HomeRedirectService
adb shell settings put secure accessibility_enabled 1
```

Télécommande : appui long sur OK (ou ≡) sur une app pour la déplacer ou la retirer. « Toutes les apps » permet d'en rajouter, et d'ouvrir le menu Amazon si besoin.
