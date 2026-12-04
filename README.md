# Ga-Olé Refacta

A Java 21 desktop arcade game about battling original elemental creatures in an animated arena and collecting reusable digital discs. Build a collection in Quick Battle or take a three-disc team through an expedition.

## Run on macOS

Use a Java 21 JDK and Maven 3.9. On a Mac with Homebrew, install Maven with `brew install maven` if `mvn` is missing. Open Terminal in the extracted project folder and run:

```sh
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export PATH="$JAVA_HOME/bin:$PATH"
mvn -version
mvn clean install
mvn -pl desktop javafx:run
```

The first build downloads dependencies, including the JavaFX libraries for your Mac's architecture. The install step makes the local modules available to the launch command. Use `mvn verify` for build and test only. Start the game from a logged-in desktop session so JavaFX can open a window.

If you're upgrading an earlier build, close the old window, run the commands from the new folder, and enter the same pilot name. The upgrade adds checkpoint and title tables when it opens your existing save.

## Play

In the hangar, choose **Expeditions**, equip a disc for **Quick Battle**, or open the **Field guide**.

### Expeditions

1. Choose **Bramble Circuit**. Clear it to unlock **Cinder Crossing**, then clear that to reach **Astral Reach** and its guaranteed Astralray finale.
2. Pick three different discs. The first you select leads. Mossmote and Reeflet are available as expedition loaners until you own them.
3. Use **Switch to** before choosing a move to bring in a reserve. A knocked-out disc stays down for the run, and the next standing reserve enters automatically. Team HP carries into the next stage. Shields and temporary power boosts reset between stages.
4. After stage one, pick **Rest stop** to restore 25% of max HP to each standing disc before the regular stage-two fight, or take the **Risky detour** to face a tougher encounter pool. The detour leaves team HP as it is.
5. Astralray telegraphs **Starfall** on the turn it first survives at half HP or lower. Starfall fires after your next attack. Use a shield, switch to a healthier disc, interrupt the charge, or finish Astralray first.
6. Win all three stages to clear the route. A wild creature that escapes capture still counts as a stage win. Your best medal for each route stays on the board. A clear with zero or one capture earns Bronze, two earns Silver and three earns Gold.

After either of the first two stages, **Suspend run** returns to the hangar. You can also close the window once the checkpoint is saved. Sign in as the same pilot and choose **Resume expedition**. The checkpoint retains HP, downed discs, team order, active disc and captures. If you close during a battle, the run resumes from its previous completed stage.

### Battle and collection

- Choose a move and stop the attack wheel on **Glance**, **Solid**, or **Critical**. The arena plays the attack, hit reaction and any counterattack in order. Use **Skip animation** to reveal the resolved turn immediately. The move buttons show the type multiplier and any effect. Shields block damage from the next hit. Healing restores HP up to the disc's maximum. A power boost applies to the disc's next attack. Shield breakers remove protection before dealing damage. An interrupt cancels a pending charge if it deals damage.
- Six creature elements each counter two others. An advantage doubles damage. A resisted or same-element hit deals half damage. Other matchups and Neutral moves use a ×1 multiplier. See **Field guide → Element matchups** for the full chart.
- Once the wild creature reaches zero HP, stop the capture wheel. The highlighted capsule shows your odds for that encounter. Successful catches add a disc or increase its copy count.
- **Challenges** show collection goals and permanent title rewards. Clear a route with three Bloom discs to earn **Bloom Vanguard**. Catch any route boss with all three discs standing to earn **Clean Capture**.
- **Quick Battle** uses one owned disc and a weighted wild encounter. The **Field guide** shows owned discs, creatures from completed encounters, and hidden entries for creatures you have yet to discover.

Pilot names, completed encounters, checkpoints, route results, titles, and disc quantities live in `~/.gaole-reengineered/progress.sqlite`. Each finished stage saves its encounter and any capture immediately. Finished or defeated runs save their final result and remove the checkpoint. Pilot names are case-sensitive. To use a separate save file:

```sh
JAVA_TOOL_OPTIONS="-Dgaole.db=/absolute/path/to/progress.sqlite" mvn -pl desktop javafx:run
```

### Element counters

| Element | Strong against | Weak to |
| --- | --- | --- |
| Ember | Bloom, Gale | Tide, Stone |
| Tide | Ember, Stone | Bloom, Spark |
| Bloom | Tide, Spark | Ember, Gale |
| Gale | Bloom, Stone | Ember, Spark |
| Spark | Tide, Gale | Bloom, Stone |
| Stone | Ember, Spark | Tide, Gale |

Gustwing (Gale), Voltrill (Spark), and Slatehorn (Stone) appear in Quick Battle and on Bramble Circuit, Cinder Crossing, and Astral Reach respectively. The new Fernshell and Chimefin can appear in Quick Battle or on risky detours. Fernshell's Bramble Drill breaks a shield; Chimefin's Riptide Bell can interrupt a charge. Captured discs can join expedition teams.

## Source map

| Maven module | Responsibility |
| --- | --- |
| `domain` | Creature and move values, combatants, team health, elemental matchups, and battle transitions |
| `application` | Pilot session, expedition rules, and interfaces for the catalog and save store |
| `infrastructure` | Weighted file catalogs and transactional SQLite adapter |
| `desktop` | JavaFX screens, animation, input, and construction of the adapters |

The [UML diagrams](docs/UML.md) cover battle states, expedition progression, and class relationships. The [architecture decisions](docs/ARCHITECTURE.md) explain team state, route configuration, and save guarantees.

The [creature catalog](infrastructure/src/main/resources/creatures.txt) defines stats, quick-battle weights, and moves. A move is `name:element:power` with optional `:effect:amount` fields. The [route catalog](infrastructure/src/main/resources/routes.txt) lists routes in unlock order, with three stage encounter pools, a fixed finale, and a separate detour pool per route. Keep creature and route IDs stable so saved records still refer to the same entries. Rebuild after editing either catalog.

## Verification

The full Maven build and 20 deterministic tests passed on Apple silicon with Java 21. The tests cover combat effects, the boss telegraph, both route choices, checkpoint migration and replay safety, route progression, and title rewards. A headless JavaFX run rendered all eleven creature designs and verified uninterrupted turn playback, locked battle controls during animation, and saving a capture before its animation finished. A separate run used the skip control through expeditions and an Astralray fight. The development session had no visible macOS display attached.

## Arcade inspiration and credits

The official Malaysian release material identifies Pokémon Ga-Olé as an arcade game with reusable disks whose compatibility depended on the arcade version. This project adapts the collectible-and-equip loop into a local digital library. [Official Malaysian arcade announcement](https://my.portal-pokemon.com/goods/pokemon_ga-ole_part1_is_launched_coming_january_27th_thursday/) · [Official disk compatibility notice](https://my.portal-pokemon.com/goods/pokemon_ga-ole_legend_part1_is_launching_in_malaysia/)

The battle rules, roster, expedition system, roulette timing and odds are original desktop rules. The unofficial project uses original creature names and original illustrations drawn on a JavaFX canvas.

## Industrial Terminal art direction

The creature sprites are original text-grid masks in `CreatureArt.java`. Each mask uses a small set of values for transparent cells, shadows, solid areas, and highlights. The field draws those masks alongside the existing gameplay readouts and animations.

Visual references include [Cogmind's tileset development notes](https://www.gridsagegames.com/blog/2015/02/ascii-vs-tiles/) for keeping silhouettes readable at a small size, and [Duskers by Misfits Attic](https://misfitsattic.com/) for its equipment-console presentation.

The interface uses the platform font for actions and headings, with monospaced type for readings. Health is shown as an exact value above a segmented indicator. The typography follows the [GNOME typography guidance](https://developer.gnome.org/hig/guidelines/typography.html). [Cogmind's UI animation notes](https://www.gridsagegames.com/blog/2013/11/gui-animation/) informed the use of changing meter states during battle.

The black-and-white theme uses a two-color battle surface and the [Pixelify Sans font](https://github.com/eifetx/Pixelify-Sans). The bundled font's SIL Open Font License is in [OFL.txt](desktop/src/main/resources/fonts/OFL.txt).
