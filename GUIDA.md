# Guida PowerKeys

Tutto quello che fa la mod nella versione Fabric 1.21.4: cavalcare qualsiasi mob, companion e guardiani, oggetti craftabili, proiettili e 147 azioni nel menu poteri, ognuno con il suo tasto e senza mana.

Ogni potere si usa dal menu PowerKeys (Tastierino \*) oppure con un tasto assegnato in Opzioni → Comandi → PowerKeys. Dove scritto “accovacciato”, tieni premuto Shift mentre usi il potere.

## Cavalcare qualsiasi mob

Con la **Sella universale** fai clic destro su un mob e ci sali sopra. La sella non si consuma. Se il mob non era di nessuno diventa tuo guardiano; un companion resta companion.

- **Mob di terra**: WASD, Spazio salta, tasto Scatto corre, salgono i blocchi da soli (altezza passo configurabile). Shift per scendere.
- **Sull’acqua**: un mob di terra cavalcato viene spinto verso l’alto quando l’acqua supera la sua soglia di salto, quindi resta a galla e attraversa fiumi e laghi invece di affondare.
- **Volanti** (phantom, ghast, ape, allay, vex, blaze, pipistrello, pappagallo, wither): volano dove guardi, Spazio sale.
- **Acquatici** (delfino, calamaro, guardian, pesci, tartaruga, axolotl, annegato): nuotano in 3D sott’acqua seguendo lo sguardo.
- **Ragno**: si arrampica sui muri se vai avanti contro una parete.
- **Niente danni da caduta** per il mob cavalcato.
- **Cavalli** (anche le razze di Icy's Better Horses): la Sella universale li doma subito, li porta a legame pieno (tutti i cuori, quindi tutte le abilità della razza) e li guidi immediatamente, senza sella vanilla. Funzionano i tasti di Icy (andature, impennata, carica, visuale libera). Clic destro a mano vuota su un mob vicino: **calcio**. Con una sella vanilla il cavallo torna al controllo normale.
- **Mutant Monsters**: cavalcabili con la Sella universale e trasparenti in prima persona se grandi. Clic destro a mano vuota sul bersaglio che guardi: se è vicino usano a turno i loro attacchi ravvicinati, se è lontano quelli a distanza. Il tasto mossa speciale scorre tutte le mosse. Zombie mutante: schianto, lancio, ruggito. Scheletro: colpo, morsa delle costole, tiro, raffica. Enderman: colpo, telesmash, lancio di blocchi, urlo. Creeper: balzo esplosivo, carica, creeper minion. Golem di neve: blocco di ghiaccio. Spider pig: balzo. Le loro mosse non feriscono il cavaliere né i suoi compagni.
- **Mowzie's Mobs**: i mob combattono con le loro mosse originali; l'attacco indica il bersaglio che guardi, il tasto mossa speciale fa partire a rotazione le mosse caratteristiche.
- **Cavalcature enormi** (larghe almeno 2 blocchi o alte almeno 3) diventano trasparenti in prima persona, solo per chi le cavalca.
- Maiali, strider e cammelli restano vanilla.

### Attacchi da cavallo

Il mob che cavalchi attacca in corpo a corpo se il bersaglio è a portata; altrimenti tira il suo colpo verso il bersaglio o, senza bersaglio, dove guardi.

- Ender Dragon: palla del drago. Breeze: carica di vento. Evoker: fila di zanne.
- Blaze, Ghast, Wither, Snow Golem, Strega, Lama, Shulker: il loro proiettile (lo Shulker insegue il bersaglio).
- Guardian: raggio nella direzione dello sguardo. Warden: Sonic Boom anche senza bersaglio.
- Archi, balestre e tridenti equipaggiati sparano anche a vuoto. Il Creeper non ferisce il suo cavaliere.
- Ender Dragon: sterzo con WASD, salto e scatto (da provare).

### Cavalcatura personale

Fino a 4 profili, ognuno con tasti propri per **chiamarla** (Ins), **mandarla a casa** (Canc) e rientro. Nome modificabile (la schermata propone “Thiago”).

Cavallo domato e sellato: salute 60, velocità 0,8, salto 1, armatura 10, robustezza 10, passo 3, scala 1,25, immune al fuoco e alle spinte. Il server controlla che sia davvero tua.

## Companion e guardiani

**Guardiano**: presidia il punto dove l’hai creato (o quello che gli assegni), difende la zona e ci torna. Non ti segue. Quelli evocati dal potere durano 120 s (configurabile).

**Companion**: ti segue o resta fermo, si richiama, ha una casa, si lega al guinzaglio e **rinasce** vicino a te 60 s dopo la morte. È più resistente e immune al fuoco.

- Tastierino 3 segui/resta · Tastierino , attacca ciò che guardi.
- Tastierino 9 / 8 / 7 evoca guardiano / tipo successivo / precedente. Qualsiasi mob, più le combo “Piglin su Hoglin” ed “Errante su orso polare”.
- **Preset**: 4 slot per companion e guardiani, ognuno con il suo tasto. Puoi salvare una coppia (cavalcatura + passeggero): lo stesso tasto le evoca insieme, con salute 40, velocità 0,25, salto 0,7.
- Shift + clic destro con un totem su una tua creatura la libera.
- **Corno del Compagno**: corno di capra + un colorante qualsiasi (banco da lavoro; il colore delle bande è quello del colorante, si può ricolorare). Shift + clic destro puntando una tua creatura: il corno si lega a lei, diventa incantato e ne porta il nome. Poi clic destro in qualsiasi direzione la **teletrasporta da te** (da qualsiasi distanza o dimensione, se è caricata); puntato su di lei la **rimanda a casa**, dove resta ferma.

## Oggetti da creare

I poteri non richiedono oggetti. Questi sì.

**Sella universale**: per cavalcare qualsiasi mob, non si consuma
```
cuoio  cuoio  cuoio
guinz. perla  guinz.
ferro  .      ferro
```

**Totem del Controllo** (64 usi)
```
oro   lapis  oro
smer. mela d'oro smer.
oro   lapis  oro
```

**Totem della Fiducia**
```
oro   ametista  oro
smer. mela d'oro smer.
oro   ametista  oro
```

Il Totem del Controllo crea un guardiano; il Totem della Fiducia crea un companion, o promuove un guardiano.

**Bastone della Discordia**: fa combattere due mob tra loro
```
.      occhio   ametista
.      oro      occhio
basto. .        .
```
*(occhio = occhio di ragno fermentato)*

- Punta il primo mob (fino a 48 blocchi) e usa il bastone: si illumina. Punta il secondo: si attaccano a vicenda.
- Punta di nuovo il primo, oppure accovacciati e usalo a vuoto, per annullare.
- La rissa finisce quando uno muore, se si allontanano oltre 64 blocchi o dopo 2 minuti.
- I mob senza un attacco, come le mucche, non combattono.

## Tasti principali

Tutti riassegnabili. Se usi ancora CommandKeys o reWASD, spegni i loro profili: Bloc Maiusc, Ins, Canc, Pausa, Alt destro e mouse 4 farebbero due cose.

| Azione | Tasto predefinito |
|---|---|
| Menu PowerKeys | Tastierino `*` |
| Spara proiettile scelto (tieni premuto = raffica continua) | Bloc Maiusc |
| Proiettile successivo / precedente | Tastierino 6 / 4 |
| Raffica (5 colpi) | — |
| Rimuovi i miei proiettili | Alt Gr / Alt destro |
| Evoca guardiano / tipo successivo / precedente | Tastierino 9 / 8 / 7 |
| Teletrasporto chorus | Tasto mouse 4 |
| Giorno + sereno | Pausa |
| Compagni: segui/resta · attacca ciò che guardi | Tastierino 3 · Tastierino `,` |
| Evoca preset compagno/guardiano (slot 1–4) | non assegnati (un tasto distinto per ogni slot) |
| Chiama la cavalcatura · mandala a casa | Ins · Canc |
| Barriera, Zanne ad area, Combattimento, Aura indebolente, Scatto, Colpo chorus, Vai dal giocatore, Flora (fioritura/radici/spine), Richiama compagni, Imposta casa, Disattiva tutto | non assegnati (usa il menu o assegnali tu) |
| Un tasto per ogni tipo di proiettile ("Spara: Freccia", …) | non assegnati |
| Mossa speciale in sella | non assegnato |

## Proiettili

Un lanciatore unico: freccia, freccia spettrale, tridente, palla di neve, uovo, perla di Ender, ampolla di esperienza, palla di fuoco grande e piccola, teschio di Wither, palla del drago, carica di vento, proiettile di shulker, sputo di lama, TNT.

Le frecce sparate non si raccolgono. Lista e velocità sono in `config/powerkeys.json`: puoi aggiungere qualunque entità non vivente.

## Configurazione

File `config/powerkeys.json`: `rideSpeedMultiplier`, `flySpeed`, `jumpStrength`, `stepHeight`, `guardianSeconds` (0 = permanenti), `maxGuardians`, `projectileCooldownTicks`, `burstCount`, `worldPowersOpOnly` (giorno/sereno solo per operatori), `projectiles`.

## Poteri

I poteri dei datapack originali più il porting di SVM Powers 1.76, famiglia per famiglia. Le esplosioni dei poteri non rompono blocchi e non feriscono te né i tuoi companion, salvo dove indicato.

- **Barriera protettiva** (10 s): resistenza, rigenerazione, assorbimento… e respinge i mob entro 4 blocchi.
- **Zanne ad area** (10 s): anelli di zanne dell'evocatore a 3/5/7 blocchi, ogni secondo. Non feriscono te né i tuoi compagni.
- **Teletrasporto chorus**: salto casuale come il frutto di chorus + velocità.
- **Scatto** (nuovo): teletrasporto sul blocco che guardi, fino a 32 blocchi.
- **Modalità combattimento** (10 s): forza IV, velocità, rigenerazione; i nemici vicini si illuminano e chi ti sta addosso subisce danni.
- **Aura indebolente** (8 s): lentezza, debolezza e appassimento ai nemici entro 6 blocchi.
- **Colpo chorus**: proiettile che teletrasporta a caso tutto ciò che colpisce (tranne te e i tuoi compagni).
- **Flora** (reinterpretazione delle abilità SVM originali): *fioritura* (farina d'ossa ad area + cura), *radici* (immobilizza i nemici entro 10 blocchi), *raffica di spine* (3 ondate di danni davanti a te).
- **Guardiani**: evoca qualsiasi mob del gioco (o le combo "Piglin su Hoglin" e "Errante su orso polare") come guardiano che ti difende per 120 s.
- **Copia**: Adattamento subacqueo, Visione notturna, Resistenza al fuoco e Invisibilità (10 minuti); Mushroom Refill riempie fame e saturazione; Armadillo Armor dà Resistenza II e Lentezza per 20 s; Guardians Watch applica Mining Fatigue II ai nemici entro 12 blocchi per 10 s. Inoltre: Morso velenoso, Tocco avvizzente, Autodistruzione, Palla di fuoco, Teschio di Wither, Carica di vento (accovacciato: ti lancia), Zanne della magione (accovacciato: anelli), Proiettile shulker a ricerca, Boato sonico, Soffio del drago, Lancio di ragnatela. Il menu si sfoglia a pagine.
- **Fuoco**: Fiamma (fonde ciò che hai in mano o accende fuoco), Armi di fuoco, Raffica fiammante, Estingui, Raggio ardente, Barriera di fiamme, Balzo di fuoco.
- **Esplosione**: Esplosione, Proiettile esplosivo, Scatto esplosivo, Barriera di fumo, Treno esplosivo. Non feriscono te né i compagni e non rompono blocchi.
- **Cura, altri poteri**: **Marchio**, **Diffondi salute**, **Mano amica**, **Immortalità**.
- **Morte**: Falce della Morte, Risucchio vitale, Taglio fendente, Memento mori, Mietitore liberato, Bussola della morte.
- **Ghiaccio**: Iceberg, Frantuma, Muro di ghiaccio (permanente), Lancia ghiaccio, Scivolata, Congela, Lingua di ghiaccio guidabile.
- **Acqua**: Crea acqua, Raccogli, Moto fluido, Vortice, Goccia, Acqua crescente.
- **Slime**: Sputo, Pioggia, Salto sullo slime, Slime esplosivo, Barriera, Gambe di slime, Estendi slime, Slime vivente.
- **Fulmine**: Fulmine, Filo elettrico, Carica, Zona elettrica, Segna/Evoca fulmini, Scarica.
- **Arpia**: Ali (doppio salto e planata), Piuma tagliente, Super salto, Solleva, Afferra.
- **Fase**: Fase rapida/normale/completa (attraversi i muri per 1/3/6 s), Occhi limpidi.
- **Flora**: Clima, Crea oggetto, Abilità del clima, Raccolti, Albero, Abbatti tronchi, Foresta, Giardino, Liana, Granata di cactus, Nube di spore, Fungo distorto, Liane perforanti, Campo fiorito, Schiaffo di alga, Ramo, Passo d'erba, Petali di pace, Torre di mangrovia, Attraversa muschio, Tempesta di foglie, Cuore dello scricchiolio.
- **Vuoto**: Proiettile del vuoto, Vuoto caricato, Manipola vuoto, Scambio di vuoto, Buco nero.
- **Gravità**: Campo gravitazionale, Rafforza gravità, Manipola campo, Attrazione, Bassa gravità, Inverti gravità.
- **Tempo**: Ferma il tempo, Accelera, Salto temporale, Segnatempo, Riavvolgi.
- **Dimensioni**: Portale rapido, Varco dimensionale, Varchi gemelli, Salto dimensionale.
- **Cura**: recuperi 10 punti salute (accovacciato: cura la creatura guardata); l'Aura rigenerante cura per 15 secondi te e le creature possedute entro 8 blocchi.
- **Giorno + sereno**, **Vai dal giocatore più vicino**, **Disattiva tutto**.

## Collaudo automatico

In un mondo di prova in **creativa** (meglio superflat) scrivi `/pktest` o premi “Collaudo” nel menu. La mod mette un Husk “Bersaglio” da 200 cuori a 6 blocchi, ti gira verso di lui e usa ogni potere, uno ogni 3,5 s, mentre guardi. Tra un potere e l’altro azzera tutto e ti rimette al punto di partenza.

Misura solo ciò che si può contare (danni, spostamenti, effetti, cambi di dimensione): se un potere “si sente” giusto lo giudichi tu. Le varianti accovacciate non vengono provate.

- /pktest tutti i poteri sicuri (circa 7 min)
- /pktest fire\_ una sola famiglia (prefisso: copy\_, void\_, time\_…)
- /pktest tutto include i 14 poteri che modificano il mondo
- /pktest stop o ripremi il pulsante per fermare
- In chat: **✔** effetto misurato · **•** nessun effetto misurabile · **✘** errore
- Rapporto: `powerkeys-collaudo.txt` nella cartella minecraft dell’istanza, riscritto prima di ogni potere (dopo un crash indica quale stava girando).

## Stato dei test

- Test automatici superati in una copia del modpack: cavalli di Icy e Mutant Monsters 31/31, trasparenza e Bastone della Discordia 17/17, 14 mob di Mowzie più 4 compagni.
- Non ancora confermati con una prova a mano: molte famiglie di poteri, la guida dell'Ender Dragon, i preset in coppia e le integrazioni con Mowzie, Icy e Mutant Monsters.
- Dettagli in [WORK_PLAN.md](WORK_PLAN.md).
