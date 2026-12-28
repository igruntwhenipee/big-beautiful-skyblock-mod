# Big Beautiful SkyBlock Mod

**[Join the Discord](https://discord.gg/3k6Y5eaEDU)** for help, bug reports, ideas and news.

A mining, foraging, combat and dungeons mod for Hypixel SkyBlock, for Minecraft 26.3 with Fabric. Everything is in one screen: `/bbsm`. The **Mod tutorial** button there shows you around. Hard words are explained when you point at them, so you do not need to know SkyBlock slang.

- **Guide lines** in the Glacite Tunnels and in mineshafts: tungsten, corpses and gemstones, around walls instead of through them.
- **Mine it or skip it:** says when you enter a mineshaft if it is worth your time.
- **Mineshaft Log:** remembers every mineshaft and shows which kind pays best for you.
- **Mining Guide:** step by step from the first day to max setup, for Normal and Ironman, with live prices and a picture of every HOTM tree.
- **Foraging Guide:** the same for foraging, from The Park to max setup, with the Heart of the Forest and all shards.
- **Tree Route:** on Galatea a line leads around one fixed round of fig, mangrove or helix trees, and goes on to the next one when your Tree Gift comes. Trees that somebody else has cut are passed by. The routes are by M2AT, from [Waypointer](https://waypointermod.com).
- **Shard Fusion:** click an attribute shard to see the cheapest way to get it, bought or fused, as a tree and as steps, with live prices.
- **Slayer panel:** during a slayer quest it shows how many bosses, coins and hours are left to your next slayer level, and your bosses per hour.
- **Combat Guide:** all slayers in order, for Normal and Ironman, with what you need, what each boss does, and live prices or recipes.
- **Floor Guide:** for dungeons, from the first run to Master Mode 7, for Normal and Ironman: bosses, gear, puzzles, secrets, terminals and score.
- **Best Drops:** what each dungeon floor earns an hour, and which drops are worth the most right now.
- **ADG:** the floor 7 roles of the Advanced Dungeon Guides, for every class, with marked maps.
- **ADG Line:** leads you through your role on floor 7, one step at a time: run here, clear this, blow up the gate, leap to the Mage.
- **Pad timer:** counts down to the purple and the yellow pad in the Storm fight, on floor 7 and Master Mode 7.
- **Fire Freeze timer:** when to use the Fire Freeze Staff on the Professor, on floor 3 and Master Mode 3.
- **Simple terminals:** the terminals on floor 7 are all black, with only what you have to click in green. You click everything yourself.
- **Upgrades:** the next best upgrade for mining, foraging, combat and dungeons, for Normal and Ironman. For combat you pick what you want to fight: zombies, spiders, wolves, endermen, blazes, Diana, dragons or Kuudra. It looks at your gear and at the menus you open, and needs no API key.
- **Money per hour**, measured from what you really get.
- **Best mithril or titanium block** in the Dwarven Mines.
- A bar for your pickaxe ability, live prices, themes, colors and line styles.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 26.3, and put [Fabric API](https://modrinth.com/mod/fabric-api) in your `mods` folder.
2. Get the `.jar` from this project's **Releases** and put it there, too.

## Is it safe?

You don't have to trust me, you can check:

- **All of the code is here.**
- **GitHub builds every release itself** from this code. With the [GitHub CLI](https://cli.github.com) you can prove that your file is the one it built: `gh attestation verify the-file.jar --repo igruntwhenipee/big-beautiful-skyblock-mod`
- It never reads your password or your login token.
- It does not play for you: no clicks and no movement. It guides to published places and to what you have seen yourself, it does not search for hidden blocks.

These are all the servers it talks to:

| Server | What for | What it sends |
| --- | --- | --- |
| `api.hypixel.net` | Bazaar prices, item names | nothing about you |
| `lb.tricked.pro` | auction prices | nothing about you |
| `sky.coflnet.com` | money methods, usual prices | nothing about you |
| `textures.minecraft.net` (Mojang) | pictures of the shard heads | nothing about you |
| `api.shiiyu.moe` (SkyCrypt) | your profile for Upgrades | your player id and your own key, **only if you put in a key, and nobody needs one** |

Like with every website, a server can see your IP address when the mod asks it for something. Look for yourself in [PriceFetcher.java](src/main/java/bbsm/PriceFetcher.java) and [SkyCrypt.java](src/main/java/bbsm/SkyCrypt.java). Your settings, key, log and what it remembers of your gear stay on your computer, in `config/big-beautiful-skyblock-mod`.

Mods on Hypixel are always at your own risk.

## Build it yourself

With Java 25: `./gradlew build`. The mod is then in `build/libs`.

## Credits

Coordinates come from [SkyHanni-REPO](https://github.com/hannibal002/SkyHanni-REPO) and [ShaftHelperMod](https://github.com/NotWilcode/ShaftHelperMod), both MIT. The glacite spots are a route by SoSeaL1 from the [Mining Cult Discord](https://discord.gg/mining), remade for [Waypointer](https://waypointermod.com/r/WevIn_Z3hjhNyUBN7fg_-g) by go9o. The tree places are from [Skyblock21](https://github.com/sme6en/Skyblock21) by sme6en (LGPL-3.0). Shard recipes come from [SkyShards](https://github.com/Campionnn/SkyShards) (MIT). Many numbers are from the [SkyBlock Wiki](https://hypixelskyblock.minecraft.wiki). Many HOTM trees are from the experts of the Mining Cult Discord. The floor 7 roles are the work of the Advanced Dungeon Guides Discord, retold from their page in the wiki. The places on floor 7 were compared with [Skyblocker](https://github.com/SkyblockerMod/Skyblocker), [SkyHanni](https://github.com/hannibal002/SkyHanni) and [engineerClient](https://github.com/SoftwareEngineerAndrew/engineerClient) by EngineerAndrew. The ADG pictures are made from a [map by AAAHHHHAHHAAHAAH](https://hypixelskyblock.minecraft.wiki/w/File:Goldor_Phase_Area_Top-Down_View_with_Notes.svg) in the wiki and are under [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/). Prices are from Hypixel, Tricked and SkyCofl, profiles from [SkyCrypt](https://sky.shiiyu.moe). The font is Rubik (SIL Open Font License). More in [CREDITS.txt](src/main/resources/glacite/CREDITS.txt).

The code was written with Claude Code. License: [MIT](LICENSE), except for the glacite spots, the tree places and routes, and the ADG pictures, see the credits.

Not affiliated with or endorsed by Hypixel, Mojang, Microsoft or SkyCrypt.