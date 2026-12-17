# Anvil Planner

**Spend fewer levels combining gear and enchanted books.** Select your target and up to eight matching items or books, check the finished item and the cost of each step, then apply the whole plan at the anvil. Previewing doesn't move items or spend XP.

[Download the JAR](https://github.com/shanemtosh/anvil-planner/releases/latest) · [Build and test](#build-and-test) · [Report an issue](https://github.com/shanemtosh/anvil-planner/issues)

### Example: four books, four levels saved

A diamond pickaxe with no prior work and fresh **Efficiency V**, **Mending**, **Unbreaking III** and **Fortune III** books cost **27 levels** if you apply the books one by one in that order. The planner found this **23-level** sequence in the server tests:

| Step | Left input | Right input | Levels |
| --- | --- | --- | ---: |
| 1 | Pickaxe | Efficiency V | 5 |
| 2 | Result of step 1 | Unbreaking III | 4 |
| 3 | Fortune III | Mending | 2 |
| 4 | Result of step 2 | Result of step 3 | 12 |

Prior work can change the best order. The preview shows savings only when applying inputs directly in selection order is legal and gives the same item and enchantments. The resulting prior-work penalty may differ.

## Installation

**Minecraft Java 26.4 only.** Tested with Fabric Loader 0.20.1 and Java 25. No separate Fabric API required.

> [!IMPORTANT]
> **Server owners:** Nearby storage is enabled by default. Anvil Planner does not integrate with third-party land claims, region protection or permission mods. It reads containers without invoking their usual open hooks. If you depend on those protections, disable adjacent access by adding `-Danvilplanner.storage=false` to the server's JVM options **before** `-jar`. Choosing the Inventory filter is not a server-wide restriction.

1. Download `anvil-planner-2.1.0+26.4.jar` from [Releases](https://github.com/shanemtosh/anvil-planner/releases/latest), not the source archive. Stop the game or server and remove older versions.
2. **Multiplayer:** Put the JAR in the Fabric server's `mods/` folder. Players can optionally install the same JAR on a Fabric client for the tabbed interface. A client alone cannot enable planning on an unmodded server.
3. **Singleplayer:** Put the same JAR in the Fabric instance's `mods/` folder.
4. Restart. To uninstall, remove the JAR and restart. The mod doesn't add custom items or a world format.

## Using the planner

In Survival, right-click an anvil normally. Clear the cursor and both input slots before switching modes. Sneak-use keeps its normal behavior.

| | With the optional client mod | With a stock client |
| --- | --- | --- |
| Open | Select **Planner** beside **Repair & Rename**. | Right-click the empty result slot. |
| Choose | Left-click the target, then right-click matching gear or choose books. Scroll long lists. | Left-click your target and right-click matching gear in your inventory. Use the middle row for filters and pages, the bottom row for book groups. |
| Adjust | Right-click spare gear to toggle it. Left-click a book to add a copy, right-click to remove one. | Add or remove copies the same way, or click a selected input in the top row to remove it. |
| Review | Check **Final Item**, the level balance and **Combination Steps**. | Hover over the anvil icon for cost and order, and the output for the finished item. |
| Commit | Choose **Combine All**. | Left-click the green button. |
| Cancel | Escape or **Repair & Rename**. | Escape or the grindstone. |

The first item is the target. **Other selected gear is consumed**, including its name and any custom details. For example, left-click a diamond shovel, right-click two more diamond shovels, then add a Mending book. Changing the target clears the selected spare gear. The optional client marks the target green and numbers the spare gear in orange.

Applying spends the quoted levels, consumes the selected copies and replaces the gear in its original slot. A change to a selected item, available books or the anvil can invalidate the preview. Each operation has a 12% wear roll until the anvil breaks. Wear is resolved at the end of the batch.

### Where books come from

- **Inventory** uses the main inventory and hotbar. Gear always comes from there.
- **Nearby Storage** checks the six faces touching the anvil, including below. It supports placed vanilla chests, barrels, shulker boxes and chiseled bookshelves. Both halves of a double chest must qualify. No diagonals or nested inventories.
- **All Books** combines both sources. Changing the filter clears book selections, not the gear. Books are grouped by enchantments and levels, not names or work penalties. Clicking a group picks the lowest prior-work copy, preferring inventory on ties. Hover to check its source. Two Efficiency IV copies can give Efficiency V.

Storage must be loaded, reachable and visible. Vanilla locks, blocked lids, cats, unopened loot tables and spawn protection can prevent access. If a partly visible container isn't listed, try facing it directly.

## Rules and limits

- The planner minimizes the **sum of levels**, not raw XP points. Every step must cost less than 40 levels, but a multi-step total can exceed 39.
- Select one nonstackable target and 1–8 inputs. Mix enchanted books with matching damageable gear of the same type and maximum durability. A spare must contribute durability or enchantments. Use the normal anvil for repair materials, renames, book-only combinations or Creative mode.
- Incompatible, redundant or partially applicable books can be refused. The planner won't silently discard enchantments or accept a weaker result. Curses count too.
- The exact search is bounded at 16 distinct enchantments, level 15 per type, 120,000 node pairs and 64 retained states per subset. Excessively complex selections are refused rather than approximated.
- The server replays the plan on copies using vanilla anvil menus before applying it. It doesn't run intermediate pickup hooks or grant per-step advancements. There is no crash-recovery layer. Mods changing menus, inventory, anvils or enchantments can conflict. The interface is in English.

## Build and test

Use Linux x64 with Bash, Python 3, curl, `sha256sum` and a JDK 25 on `PATH`. The reference build uses OpenJDK 25.0.2. The scripts fetch and verify the pinned Minecraft and Fabric dependencies. No game binaries, game saves or accounts are included.

```sh
bash build.sh       # Universal JAR in dist/
bash build.sh test  # Isolated server tests with simulated player actions
bash verify.sh      # Build, test and generate SHA256SUMS (also checks the pinned 2.1.0 release when applicable)
```

The [test suite](test/Checks.java) checks the order search against vanilla anvil menus, plus cancellation, level costs, conflicting books, storage access, stale previews and concurrent changes. It creates its own temporary world, not a listening multiplayer server. It does not test a remote client connection or third-party protection mods. The separate test runner is never part of the release JAR.

[GitHub Actions](https://github.com/shanemtosh/anvil-planner/actions) tests pushes and pull requests. A matching version tag publishes the tested JAR and `SHA256SUMS`.

## License and credits

[MIT](LICENSE). The [Enchantment Ordering Tool](https://iamcal.github.io/enchant-order/) inspired the goal. Anvil Planner is an independent implementation, not affiliated with or endorsed by Mojang or Microsoft.
