# PowerKeys + PowerKeys Ants (Fabric 1.21.4)

> **English:** PowerKeys lets you ride any mob, keep companions and guardians, and use about 150 powers, each with its
> own rebindable key and no mana. PowerKeys Ants is a separate add-on with rideable giant ants and ant nests. The guides
> are in Italian.

**PowerKeys**: cavalca qualsiasi mob, crea compagni e guardiani, spara qualsiasi proiettile e usa circa 150 azioni, ognuna
con il suo tasto e senza mana.

**PowerKeys Ants**: formiche giganti da cavalcare che scalano i muri, camminano sul soffitto e scavano; formiche alate;
formicai con la loro regina. È una mod separata che richiede PowerKeys.

📖 **[Guida PowerKeys](GUIDA.md)** · [Jar da scaricare](../../releases) · 🐜 **[Guida PowerKeys Ants](GUIDA_ANTS.md)**

## Requisiti

| | |
|---|---|
| Minecraft | 1.21.4 (versione principale) |
| Loader | Fabric Loader, con Fabric API |
| Java | 21 |

La mod va installata **sia sul client sia sul server**; in giocatore singolo basta il client. Se nel modpack ci sono
Mowzie's Mobs, Icy's Better Horses o Mutant Monsters, le loro creature si cavalcano con le proprie mosse.

## Contenuto

| Cartella | Cosa |
|---|---|
| `common-1.21.4/`, `fabric-1.21.4/` | PowerKeys, la versione aggiornata |
| `ants-fabric-1.21.4/` | PowerKeys Ants |
| `neoforge-1.21.4/` e `common-*` / `fabric-*` per 1.21.8, 1.21.11, 26.1.2, 26.2 | versioni più vecchie di PowerKeys, **ferme a una parte delle funzioni** |
| `ants-art/` | script e anteprime dei modelli e delle texture |
| `docs/` | risultati e screenshot dei test automatici |
| `WORK_PLAN.md`, `ANTS_SPEC.md` | diario di lavoro e specifiche |

Ogni cartella `fabric-*` e `neoforge-*` è un progetto Gradle autonomo che usa la cartella `common-*` della stessa versione.

## Compilare

Serve un JDK 21 (un JDK 25 per eseguire Gradle sui progetti 1.21.8 e successivi). Su Windows usa un percorso corto.

```bash
cd fabric-1.21.4        # oppure ants-fabric-1.21.4
./gradlew build         # jar in build/libs/
```

**Attenzione:** `fabric-1.21.4` compila anche le integrazioni con Mowzie's Mobs e Icy's Better Horses, e cerca i loro jar
in queste cartelle accanto a quella di PowerKeys:

- `mowzies-mobs-1.21.4/port/` — porting privato, non scaricabile;
- `icys-better-horses-1.21.4/port/` — [repository pubblico](https://github.com/Alexprox7/icys-better-horses-fabric-1.21.4-unofficial).

Per compilare senza, in `fabric-1.21.4`: elimina `compat/MowzieMounts.java` e `compat/IcyHorseMounts.java`, le due
registrazioni corrispondenti in `PowerKeysFabric.java` e le righe `modCompileOnly files(...)` in `build.gradle`. Tutto il
resto di PowerKeys funziona allo stesso modo.

Per **PowerKeys Ants** compila prima PowerKeys e copia il suo jar in una cartella `dist/` nella radice del repository
(`dist/powerkeys-1.0.0+mc1.21.4-fabric.jar`): senza, la build si ferma.

## Crediti e licenza

Idee riprese dai datapack Minecraft Powers, Arrow Launcher, Ride Any Mob (TheMobo), Konek's Tameable Mobs (Konek,
CC BY-NC-SA 3.0) e SVM Powers (LordGacie). Il codice è nuovo e nessun file dei datapack è incluso. PowerKeys Ants è
ispirata all'add-on Bedrock "ANTS!", con modelli e texture nuovi.

Licenza **MIT** ([LICENSE](LICENSE)): puoi usare, modificare e ridistribuire il progetto, mantenendo l'avviso di copyright.
Le mod con cui PowerKeys si integra restano sotto le licenze dei loro autori.
