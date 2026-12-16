import java.sql.Connection

fun seed(c:Connection) {
    c.createStatement().use { s ->
        if(s.executeQuery("SELECT count(*) FROM sqlite_master WHERE type='table'").use { it.next(); it.getInt(1)>0 }) return
        c.autoCommit=false
        s.executeUpdate("CREATE TABLE clients (id INTEGER PRIMARY KEY, nom TEXT, ville TEXT, statut TEXT, commandes INTEGER, total_eur REAL, inscription DATE)")
        val names=listOf("Lou Martin","Noah Vidal","Alice Bernard","Yanis Morel","Lina Nguyen","Raphaël Costa","Inès Dubois","Eliott Garcia","Rose Simon","Malo Girard","Jade Petit","Adam Laurent","Mia Mercier","Hugo Robin","Emma Roy","Jules Henry")
        repeat(128) { i ->
            val n=names[i%16].substringBefore(" ")+" "+names[(i+i/16*3)%16].substringAfter(" ")
            val city=listOf("Paris","Lyon","Bordeaux","Nantes","Lille","Marseille","Rennes")[i%7]
            val status=listOf("Actif","Actif","En attente","Actif","Inactif","Actif")[i%6]
            s.executeUpdate("INSERT INTO clients VALUES (${i+1},'$n','$city','$status',0,0,date('2026-11-18','-${i*3} days'))")
        }
        s.executeUpdate("CREATE TABLE produits (id INTEGER PRIMARY KEY, article TEXT, prix REAL)")
        s.executeUpdate("INSERT INTO produits(article,prix) VALUES ('Lampe Atlas',89.9),('Fauteuil Lune',290),('Table Oslo',450),('Vase Iris',32.5),('Tapis Alba',129)")
        s.executeUpdate("CREATE TABLE commandes (id INTEGER PRIMARY KEY, client_id INTEGER REFERENCES clients(id), produit_id INTEGER REFERENCES produits(id), quantite INTEGER)")
        s.executeUpdate("WITH RECURSIVE seq(i) AS (SELECT 1 UNION ALL SELECT i+1 FROM seq WHERE i<640) INSERT INTO commandes SELECT i,1+(i*i+17*i+i/5)%128,1+i%5,1+i%3 FROM seq")
        s.executeUpdate("UPDATE clients SET commandes=(SELECT COUNT(*) FROM commandes WHERE client_id=clients.id),total_eur=(SELECT round(sum(prix*quantite),2) FROM commandes c JOIN produits p ON c.produit_id=p.id WHERE client_id=clients.id)")
        s.executeUpdate("CREATE VIEW ventes AS SELECT article, SUM(quantite) AS quantite, ROUND(SUM(quantite*prix),2) AS revenus FROM commandes JOIN produits ON produit_id=produits.id GROUP BY article")
        c.commit()
        c.autoCommit=true
    }
}
