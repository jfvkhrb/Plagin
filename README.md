# MoneyRankShop

A Paper/Spigot Minecraft plugin for temporary rank purchases using a Vault economy provider and LuckPerms. Purchases and active-rank records are stored independently by **player UUID + world name** in SQLite.

## Features
- `/srankshop` opens an inventory rank shop.
- Temporary durations: 1, 3, 6, and 12 months (30 days per month).
- Vault economy withdrawals with balance and transaction-success checks.
- LuckPerms expiring inheritance nodes scoped to the current world context.
- SQLite purchase history and active-rank persistence.
- `/srankshop reload`, `/srankshop admin`, `/srankshop history <player>`.
- Configurable ranks, prices, materials, messages, and GUI titles.

## Requirements
- Paper 1.21.11 (recommended) or a compatible Bukkit/Paper server.
- Java 21.
- Vault plus an economy provider (for example, an economy plugin that hooks into Vault).
- LuckPerms installed, with the rank groups already created.

Vault and LuckPerms are runtime dependencies and are not bundled into this plugin. SQLite JDBC is bundled in the output jar.

## Build
Install Maven, then from this folder run:

```bash
mvn clean package
```

The plugin jar is created at:

```text
target/MoneyRankShop-1.0.0.jar
```

Copy that jar to the server's `plugins/` folder. Also install Vault, a Vault-compatible economy plugin, and LuckPerms. Restart the server, edit `plugins/MoneyRankShop/config.yml`, then run `/srankshop reload`.

## LuckPerms world contexts
This plugin grants a timed LuckPerms group inheritance node with the configured context key (`world` by default) and the player's current Bukkit world name as its value. LuckPerms must be configured to use world contexts as intended. Check LuckPerms' `include-global-world` and related context settings if world-scoped groups do not behave as expected.

Create each group in LuckPerms before adding it to `ranks.<rank-id>.luckperms-group`. Example groups: `vip`, `mvp`, `pro`.

## Per-world behavior
A purchase in `survival` does not overwrite the plugin's active-rank record in `lobby`. The SQLite primary key is `(uuid, world)`. The corresponding LuckPerms inheritance node is also scoped to the world context. Rank expiry is handled by LuckPerms' node expiry and the plugin periodically cleans its own active-rank record.

## Configuration
See `src/main/resources/config.yml`. Prices are Vault economy amounts. The four supported duration keys are `1`, `3`, `6`, and `12`. One month is treated as 30 days.

## Important notes
- Make a server backup before installing plugins or changing permission contexts.
- The plugin does not create LuckPerms groups or define their permissions; configure those in LuckPerms.
- The plugin is designed for Paper 1.21.11 and should be built against that API. Other server versions may require a different Paper API dependency.
- This project source is supplied as a starter release; compile and test it on a staging server before using it on a public server.
