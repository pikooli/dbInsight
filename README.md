# dbInsight

Client de bases de données pour macOS et Windows, écrit en Kotlin avec Compose Desktop.

## Démarrer

- Sur Mac Apple Silicon, ouvrir le DMG généré sous `build/compose/binaries/main/dmg` et déplacer dbInsight dans Applications. La compilation locale inclut Java. Elle n’est pas notariée par Apple.
- Sur Windows x64, extraire tout le fichier `build/distributions/dbInsight-windows-x64.zip` et lancer `dbInsight.bat`. Java 17 ou supérieur doit être accessible par la commande `java`. Le MSI construit sous Windows embarque Java.
- Au premier démarrage, choisir une connexion ou utiliser **Nouvelle connexion**. L’éditeur SQL exécute la requête avec ⌘ Entrée ou Ctrl Entrée.

## Navigateur et onglets

Le panneau gauche regroupe les connexions, les bases et les schémas. La flèche devant un dossier replie sa branche. La flèche devant une table SQL affiche ses colonnes et indique les clés primaires. Faire glisser la séparation verticale pour changer la largeur du panneau. Survoler un libellé tronqué pour lire son nom entier.

Cliquer sur une base pour afficher ses objets. Le filtre de gauche porte sur les objets déjà chargés. Pour inclure une autre base, la déplier une première fois. L’icône en forme d’œil affiche ou masque les schémas système. Le bouton d’actualisation du navigateur recharge le catalogue actif. Dans le pied de page, Actualiser recharge la vue active. Si la requête a été modifiée, utiliser Exécuter.

Cliquer sur une table ouvre ses données dans un onglet. **Structure** affiche les types, les clés primaires, les valeurs par défaut et la possibilité de valeurs nulles. Chaque onglet garde ses résultats, son tri, sa page et son filtre en mémoire. Un onglet déjà ouvert est réutilisé. Les résultats restent ceux de la dernière lecture jusqu’au prochain rafraîchissement. Les brouillons SQL sont temporaires. Fermer un onglet ou déconnecter son profil les efface.

| Action | Mac | Windows |
| --- | --- | --- |
| Afficher ou masquer le navigateur | ⌘ B | Ctrl B |
| Nouvel onglet SQL | ⌘ T | Ctrl T |
| Fermer l’onglet | ⌘ W | Ctrl W |
| Changer d’onglet | Ctrl Tab | Ctrl Tab |
| Revenir en arrière ou avancer hors éditeur | Option ← ou → | Alt ← ou → |

## PostgreSQL et Redis locaux

Pour les profils PostgreSQL et Redis sur `127.0.0.1`, **Ouvrir en un clic** évite le formulaire à chaque connexion. **À l’ouverture de dbInsight** active le premier profil local marqué au démarrage, dans l’ordre alphabétique. PostgreSQL charge seulement le catalogue au démarrage. Cliquer sur une table pour lire ses lignes ou sur le nom de la base pour en changer. La connexion Redis ouvre directement **Clés** sous l’index configuré.

Un profil PostgreSQL préconfiguré avec le champ `container` utilise le client Docker local pour lire le mot de passe du conteneur à chaque connexion. Ce mode nécessite la publication du port interne 5432 sur le port local indiqué et exclut le tunnel SSH. Si Docker est indisponible, vider le champ du conteneur et saisir le mot de passe manuellement.

### Dossiers Redis

Les résultats de `SCAN` proposent deux affichages dans le même onglet. **Dossiers** classe les clés par préfixe et affiche le nombre de clés chargées par branche. Cliquer sur un dossier dans le navigateur de gauche pour limiter la liste, la copie et l’export à son préfixe. Le chemin en haut permet de remonter à un dossier parent. Les clés sans séparateur restent visibles dans **Toutes les clés**.

**Liste** affiche les clés à plat. Le retour à **Dossiers** retrouve la branche consultée dans la session. Le mode et le séparateur sont mémorisés par connexion. Les dossiers sont calculés localement, sans modification de Redis. Les identifiants isolés restent dans la grille pour éviter une arborescence trop profonde. Un signe + indique que le scan est partiel et que les compteurs représentent les clés chargées.

## Connexions

**Nouvelle connexion** ouvre les paramètres du moteur. La connexion doit réussir avant l’enregistrement du profil. Pour rouvrir un profil, cliquer sur son nom. Le menu **…** de chaque profil regroupe les actions disponibles.

- **Modifier la connexion** ouvre les paramètres enregistrés. **Enregistrer** applique les modifications sans contacter le serveur et ferme la session si elle est active. **Enregistrer et se connecter** se connecte avec les nouveaux paramètres.
- **Déconnecter** ferme les onglets du profil et conserve les paramètres.
- **Retirer la connexion** demande confirmation puis supprime uniquement le profil local. La base et le fichier SQLite éventuel sont conservés.

Les profils se trouvent dans `~/.dbInsight`. Les mots de passe et l’historique ne sont pas sauvegardés. Activer TLS pour les serveurs distants et privilégier un utilisateur en lecture seule pour explorer des données sensibles.

| Moteur | Utilisation |
| --- | --- |
| PostgreSQL | Une base par profil, schémas utilisateurs, tables et vues |
| MySQL | Une base par profil, tables et vues |
| SQLite | Ouvrir un fichier local existant |
| MongoDB | Sélectionner la collection puis saisir un filtre JSON tel que `{"ville":"Paris"}`. DNS SRV active TLS. |
| Redis | Choisir un index, puis utiliser `SCAN client:*`, `GET maCle`, `TTL maCle`, `TYPE maCle`, `HSCAN maCle`, `SSCAN maCle`, `LRANGE maCle` ou `ZRANGE maCle`. Lecture seule, clés texte. |

Chaque exécution ouvre une nouvelle connexion. Les écritures SQL sont validées immédiatement en mode autocommit. L’éditeur demande confirmation pour les requêtes SQL personnalisées. Utiliser une seule instruction par exécution. La confirmation ne remplace pas les permissions du serveur.

L’aperçu SQL et MongoDB affiche 100 lignes par page. Sans ordre explicite, l’ordre peut changer entre les pages. Les requêtes personnalisées affichent jusqu’à 1 000 lignes. Les scans Redis sont bornés et peuvent être partiels. Le tri, le filtre et l’export s’appliquent aux résultats chargés. Les valeurs sont converties en texte pour la grille et le JSON, sauf les valeurs nulles. Les binaires SQL sont représentés par leur taille. Le CSV préfixe les cellules qui ressemblent à des formules. Ces exports servent à consulter les données et ne constituent pas une sauvegarde.

## Développement

Utiliser un JDK Temurin 17 avec JAVA_HOME configuré et le wrapper Gradle fourni.

```sh
./gradlew run
./gradlew test
./gradlew packageDmg
./gradlew windowsZip
```

Sous Windows, exécuter `gradlew.bat test packageMsi` avec WiX 3 installé. Le workflow manuel GitHub Actions **Installateur Windows** produit aussi le MSI. Les installateurs se trouvent dans `build/compose/binaries/main`.

Les tests standards couvrent SQLite, les exports et une simulation MongoDB en mémoire. Le test optionnel `localServers` utilise des fixtures dédiées sur localhost avec `DBINSIGHT_TEST=1`. Voir `DriversTest.kt` pour les ports et données attendus.

## Nouveautés de la version 1.1

### Accéder aux bases et aux tables

Dans **Nouvelle connexion**, renseigner l’hôte et le compte, puis cliquer sur **Lister**. Si le champ est vide, le client utilise postgres, information_schema ou admin comme point d’entrée. Si ce point d’entrée est inaccessible, indiquer une base autorisée. Une fois connecté, cliquer sur la base dans la barre latérale pour en changer. PostgreSQL permet de choisir un schéma ou d’afficher les schémas système. Les objets affichés dans les catalogues ne sont pas forcément lisibles avec les permissions du compte. Les tables temporaires d’une autre session ne sont pas disponibles.

### Utiliser un tunnel SSH

1. Dans **Base de données**, indiquer la destination telle qu’elle est accessible depuis le serveur SSH, par exemple 127.0.0.1 et 27017 pour MongoDB sur le serveur lui-même. Les identifiants de cet onglet sont ceux de la base.
2. Dans **Tunnel SSH**, activer le tunnel et saisir l’hôte, le port et le compte du serveur SSH. Choisir une clé privée avec sa phrase secrète éventuelle, ou un mot de passe.
3. Par défaut, la vérification utilise le fichier ~/.ssh/known_hosts. Une empreinte SHA256 explicite a priorité. Pour un serveur inconnu, comparer l’empreinte à celle fournie par l’administrateur via un canal de confiance avant de l’enregistrer. Le client ne modifie pas known_hosts.
4. Cliquer sur **Tester**, puis **Enregistrer et se connecter**. Seuls les paramètres, le chemin de clé et l’éventuelle empreinte sont enregistrés.

Le tunnel ouvre un port temporaire lié à 127.0.0.1 pour chaque opération et le ferme ensuite. Le serveur SSH doit autoriser le transfert TCP. MongoDB utilise un hôte fixe en mode direct. DNS SRV est incompatible avec ce mode. SSH couvre le trajet jusqu’au serveur SSH. Le réglage TLS de la base reste distinct et la vérification du certificat côté pilote se fait sur 127.0.0.1 avec le tunnel. Les certificats limités au nom DNS distant ne correspondent donc pas à cette adresse.

### Copier les résultats

Cliquer sur une cellule, glisser pour sélectionner un rectangle ou utiliser Maj+clic. Cliquer sur le numéro pour prendre toute la ligne. Double-cliquer ou appuyer sur Entrée pour inspecter.

| Mac | Windows | Action |
| --- | --- | --- |
| ⌘C | Ctrl+C | Copier les cellules |
| ⌘⇧C | Ctrl+Maj+C | Inclure les noms des colonnes |
| ⌘A | Ctrl+A | Sélectionner la page filtrée |
| Échap | Échap | Effacer la sélection |

La copie simple restitue la valeur entière, même si elle est tronquée à l’écran. La copie multiple sépare les colonnes par des tabulations et représente NULL par une cellule vide. Les valeurs sont copiées brutes. Vérifier les données non fiables avant de les coller dans un tableur qui interprète les formules.
