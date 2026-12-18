# PowerKeys Ants — specifica (bozza da approvare)

Mod separata (`ants-fabric-1.21.4/`, jar proprio) che **richiede PowerKeys**. PowerKeys funziona identico senza Ants.
Ispirata ad "ANTS! Addon" (Bedrock): meccaniche riprese, **modelli e texture nuovi** (niente asset dell'add-on originale).
Stato: tranche 1–8 compilate; 2–8 verificate dal collaudo automatico (vedi WORK_PLAN.md), non ancora in gioco dall'utente. Tasto scavo: R (non X). Ogni numero qui sotto è una proposta.

## 1. Entità

| Formica | Vita | Comportamento | Addomesticabile | Note |
|---|---|---|---|---|
| Minuscola | 4 | ostile, velocissima, morso con Veleno 2 s | no | in gruppo |
| Piccola (operaia selvatica) | 10 | ostile | no | |
| Rossa / Marrone (media) | 20 | neutrale; attacca illager e altri artropodi | no | non si attaccano tra loro |
| Gigante | 40 | neutrale, segno verde sul dorso | **sì** | la cavalcatura |
| Soldato | 30 | difende il formicaio, mandibole grandi | no | |
| Regina | 150 | resta nella camera; morso che **ignora l'armatura** | conquistabile | mini-boss |

Spawn: deserti (comuni), pianure e savane (rare). Varianti di colore rare, una tingibile con i coloranti.

Ogni taglia ha un **modello proprio** (proporzioni, mandibole, dettagli), non solo una scala diversa.

## 2. Formica gigante (cavalcatura)

- Base tecnica: la stessa dell'asino vanilla. Ne derivano: addomesticamento salendoci sopra, **sella normale**, slot armatura, **baule**. Vale anche la Sella per mob di PowerKeys (compagni, preset, guardiani come ogni mob).
- Cura e nutrimento: zucchero, mela, fetta d'anguria, anguria luccicante. Accovacciato + clic destro = seduta / in piedi.
- Velocità: un po' sotto un cavallo veloce in pianura, ma niente rallentamento su sabbia, anima, neve, ragnatele.
- Danno da caduta ridotto in base all'armatura (non 100%): niente 30%, cuoio 45%, ferro 60%, oro 60%, diamante 75%, netherite 85% e immunità a fuoco e lava.
- Danno da mischia ridotto: dall'armatura vanilla del cavallo, più un 20% fisso (chitina).

### Poteri della formica (tasti PowerKeys, ribindabili)

| # | Potere | Funzionamento |
|---|---|---|
| A | **Posa bassa** | Hitbox 0,9 di altezza: passa nei buchi 1x1. Il cavaliere va sdraiato "dentro" la formica, niente soffocamento. |
| B | **Scavatrice** | In posa bassa la formica scava davanti a sé ogni pietra e minerale alla velocità di un **piccone di diamante**. La pietra diventa pietrisco come col piccone. Il **potere frantumante cuoce i minerali**: ferro → lingotto, oro → lingotto, rame → lingotto, ferro/oro grezzo dei blocchi grezzi → blocchi; diamante, smeraldo, carbone, lapis, redstone e quarzo cadono come di norma. Drop nel baule della formica se c'è, altrimenti a terra. Niente Fortuna, niente Tocco di velluto. |
| B+ | **Mandibole d'acciaio** | Oggetto craftabile con **2 lingotti di netherite**. Equipaggiato, scava più veloce di un piccone di netherite con Efficienza V e fa un tunnel 2x2 se non sei in posa bassa. **Incantabili** al tavolo e all'incudine: Fortuna (opzionale: moltiplica i minerali, anche quelli cotti), Efficienza, Indistruttibilità, e gli incantesimi da arma (Affilatezza, Anatema degli artropodi, Aspetto di fuoco). Equipaggiabili **anche sulla regina**: lì gli incantesimi da arma aumentano il danno del suo morso. |
| C | **Arrampicata** | Contro una parete sale in verticale, consumando stamina. La stamina si ricarica a terra. |
| D | **Soffitto (opzione B)** | Dalla parete passa al soffitto, finché ha stamina. Formica e cavaliere capovolti (visibile anche agli altri). La camera ruota lentamente fino a capovolgersi. **Sperimentale**: interruttore in config, perché è la parte che può litigare con Do a Barrel Roll, Iris e Sodium. |
| E | **Zucchero** | Dato in sella: Velocità II, salto alto, stamina piena e inesauribile per 30 s. **Nessun calo dopo, nessuna ricarica**: più zucchero = si rinnova. |
| F | **Mandibole (trasporto)** | Afferra il blocco o il mob davanti. Logica tutta nostra, **non limitata da Carry On** e compatibile (tasto diverso). Dettagli al §3. |
| G | **Acido formico** | L'attacco in sella (tasto attacco già esistente): spruzzo a corto raggio, danno + **Avvizzimento 1,5 s a ogni colpo**. |
| H | **Torna a casa** | La formica registra la pista feromonica (ultimi ~2000 blocchi di strada). Il tasto la fa tornare da sola alla tana o al punto segnato, anche con te in sella. Ripremi per fermarla. |
| I | **Ponte vivente** | Davanti a un vuoto (max 12 blocchi), le formiche del tuo formicaio o carovana formano un ponte. Sotto: blocchi barriera temporanei (invisibili, solidi). Sopra: formiche distese che si muovono appena. Dura 20 s, poi si scioglie. Senza formiche vicine compaiono formiche evocate solo per il ponte. |

### Carovana
Le formiche addomesticate **non sedute** ti seguono in fila indiana. Ognuna può portare un baule o un carico nelle mandibole. Le sedute restano dove sono.

## 3. Trasporto con le mandibole (regole di sicurezza)

- **Mob**: tolti dal mondo e salvati interi nella formica (inventari, armature, scambi, nome, effetti). Disegnati tra le mandibole senza intelligenza: niente esplosioni o frecce mentre li porti. Nessuna lentezza.
- **Qualsiasi mob**, anche pesante o ostile (golem di ferro, devastatore, villager, altre formiche). **Esclusi**: giocatori, boss (drago, wither), mob con passeggeri giocatore. Chi ha passeggeri non giocatori: prima li fa scendere.
- **Niente catene**: non afferra chi sta già trasportando qualcosa.
- **Blocchi**: qualsiasi blocco con il suo contenuto, **bauli doppi interi**. Il baule doppio si posa solo se c'è posto per entrambe le metà, altrimenti suono di errore e resta in bocca.
- **Crash o uscita**: il carico è salvato sulla formica e c'è ancora al rientro. Se la formica muore, il carico cade dove muore (mob rilasciato vivo, blocco piazzato o droppato).
- Con Carry On installato: le sue liste dei divieti **non** valgono per la formica (decisione dell'utente). Resta solo la lista di sicurezza qui sopra.

## 4. Formicai e regina

- Struttura generata: cumulo di terra o sabbia in superficie, tunnel 1x1 e 2x2, camera centrale con la regina. Solo nei chunk nuovi.
- Operaie: raccolgono gli oggetti a terra e li portano in camera. Soldati: attaccano chi rompe il nido.
- **Conquista**: sconfiggi i soldati presenti, poi dai alla regina 8 zucchero e 4 miele. Diventa tua e il formicaio diventa la tua base:
  - le operaie portano gli oggetti in un baule della camera;
  - la regina ti cura e ti sfama se le stai accanto (trofallassi);
  - depone **uova di formica gigante** (una ogni 20 minuti di gioco, max 3 in attesa).
- La regina non è cavalcabile e non si muove dalla camera. Se muore, il formicaio torna selvatico.

## 5. Ricette

- Mandibole d'acciaio: 2 lingotti di netherite + (da decidere: ferro / denti di formica soldato).
- Uova di formica gigante: solo dalla regina (niente ricetta).

## 6. Modelli e animazioni

- Modelli a cubi in stile Minecraft (l'unico che il motore delle entità disegna). Animazioni a fotogrammi chiave con il sistema vanilla (lo stesso del Warden e del cammello): niente librerie esterne.
- **Blender 4.4** (già sul PC, nessun plugin necessario): lo uso in background per **renderizzare anteprime** di ogni modello da più lati, da approvare prima di scrivere il codice di rendering.
- Texture disegnate da noi.

## 7. Tranche proposte

1. Struttura mod Ants + formica gigante cavalcabile (sella, baule, cura, seduta) + modello e anteprime. **Compilata 10/12/2026, armatura rinviata.**
1b. Armatura della formica (accetta le armature da cavallo, aspetto proprio, riduzioni del §2). **Compilata 10/12/2026**; netherite rinviata (non esiste un'armatura da cavallo di netherite: serve un oggetto nostro).
2. Posa bassa, scavatrice con minerali cotti, mandibole d'acciaio. **Compilata 10/12/2026** (con le mandibole in piedi scavano 3x3 invece di 2x2, così ci passi in sella).
3. Trasporto con le mandibole. **Compilata e verificata dal collaudo automatico 10/12/2026.**
4. Arrampicata, zucchero, acido formico. **Compilata 10/12/2026.**
5. Soffitto con camera che ruota (sperimentale). **Compilata e verificata dal collaudo automatico 10/12/2026**; disattivabile in `config/powerkeys_ants.properties`.
6. Formiche piccole, minuscole, rosse, marroni, soldati. **Compilata e verificata dal collaudo automatico 10/12/2026.**
7. Formicai, regina, conquista, uova. **Compilata e verificata dal collaudo automatico 10/12/2026** (trofallassi entro 6 blocchi, un uovo per giorno di gioco).
8. Carovana, torna a casa, ponte vivente. **Compilata e verificata dal collaudo automatico 10/12/2026.**

Ogni tranche: compilata ≠ verificata in gioco, registrata in WORK_PLAN.md.

## 8. Migliorie 11/12/2026 (richieste dall'utente)

- Niente salto: gradino di 1 blocco, il resto si scala. Niente stamina su muro e soffitto (aggrappata a muro senza input).
- Soffitto: girata automatica di 180° al passaggio muro → soffitto.
- Tana: ultimo zucchero dato a mano a formica non cavalcata.
- Ponte vivente: le formiche emergono dalla terra vicina e camminano al loro posto.
- Regina: conquistata ha tutti i poteri della gigante più i suoi (vita 150, morso anti-armatura, trofallassi, uova).
- **Formica alata**: tutto della gigante tranne lo scavo; doppio spazio = volo stazionario (formica a tre quarti, quasi verticale) ↔ planata stile elytra; zucchero in aria = razzo.
