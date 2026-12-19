package de.nickplugin;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Prozeduraler Generator fuer realistisch klingende Minecraft-Namen.
 * Es gibt keine feste Namensliste: Woerter, Praefixe, Silben, Tags, Zahlen, Leetspeak und
 * Gross-/Kleinschreibungs-Muster werden pro Aufruf neu kombiniert (viele Millionen Moeglichkeiten).
 */
public final class NameGenerator {

    private static final Pattern VALID = Pattern.compile("^[A-Za-z0-9_]{3,16}$");

    private static final String[] WORDS = split(
            // Tiere & Fabelwesen
            "Wolf,Fox,Bear,Tiger,Lion,Eagle,Hawk,Falcon,Raven,Crow,Owl,Shark,Whale,Dolphin,Panda,Koala,Otter,Badger,"
          + "Lynx,Panther,Jaguar,Cobra,Viper,Python,Gecko,Turtle,Frog,Toad,Bat,Moth,Wasp,Hornet,Spider,Scorpion,Mantis,"
          + "Rabbit,Bunny,Hamster,Mouse,Squirrel,Beaver,Moose,Elk,Stag,Buffalo,Rhino,Hippo,Zebra,Giraffe,Camel,Llama,"
          + "Alpaca,Sheep,Goat,Horse,Pony,Duck,Goose,Swan,Penguin,Parrot,Dino,Dragon,Phoenix,Griffin,Unicorn,Kraken,"
          + "Hydra,Golem,Goblin,Orc,Troll,Elf,Dwarf,Pegasus,Sphinx,Yeti,Cerberus,Basilisk,Wyvern,Gryphon,"
            // Rollen & Charaktere
          + "Wizard,Witch,Knight,Archer,Ranger,Rogue,Paladin,Samurai,Ninja,Pirate,Viking,Gladiator,Spartan,Titan,Giant,"
          + "Zombie,Skeleton,Ghost,Phantom,Vampire,Demon,Angel,Reaper,Hunter,Slayer,Killer,Sniper,Assassin,Warrior,"
          + "Soldier,Captain,Commander,Pilot,Racer,Driver,Gamer,Builder,Miner,Farmer,Crafter,Digger,Smith,Baker,Chef,"
          + "Hero,Villain,Champion,Master,Legend,Boss,Chief,Mage,Healer,Tank,Bandit,Outlaw,Wanderer,Nomad,Scout,Guardian,"
            // Items & Essen
          + "Sword,Axe,Bow,Arrow,Shield,Armor,Helmet,Pickaxe,Shovel,Diamond,Emerald,Gold,Iron,Coal,Redstone,Lapis,"
          + "Obsidian,Quartz,Netherite,Cobble,Stone,Rock,Brick,Dirt,Sand,Gravel,Clay,Wood,Log,Leaf,Apple,Carrot,Potato,"
          + "Melon,Pumpkin,Cookie,Cake,Pizza,Burger,Taco,Waffle,Toast,Bacon,Cheese,Pepper,Mango,Banana,Lemon,Cherry,"
          + "Berry,Coffee,Cola,Candy,Sugar,Honey,Milk,Muffin,Donut,Noodle,Pretzel,Pancake,Pudding,Cupcake,"
            // Natur & Elemente
          + "Fire,Ice,Frost,Snow,Storm,Thunder,Lightning,Blaze,Flame,Ember,Ash,Smoke,Shadow,Night,Dawn,Dusk,Moon,Sun,"
          + "Star,Comet,Galaxy,Cosmos,Void,Nova,Pulse,Wave,Ocean,River,Lake,Rain,Cloud,Wind,Breeze,Tornado,Quake,"
          + "Volcano,Mountain,Forest,Jungle,Desert,Tundra,Swamp,Cave,Canyon,Island,Meadow,Garden,Flower,Rose,Lotus,"
          + "Clover,Maple,Oak,Pine,Willow,Bamboo,Cactus,Mushroom,Glacier,Aurora,Eclipse,Horizon,Thorn,Vine,Reef,"
            // Technik & Gaming
          + "Pixel,Byte,Bit,Code,Hack,Cyber,Robot,Droid,Cyborg,Laser,Turbo,Rocket,Jet,Engine,Gear,Matrix,Vector,Glitch,"
          + "Lag,Ping,Noob,Pro,Rage,Fury,Chaos,Havoc,Mayhem,Wrath,Venom,Toxic,Neon,Retro,Arcade,Joystick,Console,"
          + "Stream,Clip,Loot,Quest,Raid,Spawn,Respawn,Combo,Crit,Boost,Sprint,Parkour,Redstoner,Bedrock,Ender,Nether,"
            // Deutsch
          + "Blitz,Schatten,Feuer,Wolke,Hase,Drache,Ritter,Held,Jaeger,Baer,Adler,Fuchs,Falke,Donner,Sturm,Nebel,"
          + "Flamme,Stern,Mond,Sonne,Wald,Berg,Meer,Zauber,Geist,Nacht,Eisen,Kaiser,Koenig,Prinz,Pirat,Kapitaen,Keks,"
          + "Brezel,Wurst,Bruder,Boss,Pate,Meister,Tiger,Panzer,Rakete,Bagger,Kumpel");

    private static final String[] PREFIXES = split(
            "Dark,Epic,Ultra,Mega,Super,Hyper,Turbo,Cyber,Neo,Nova,Alpha,Omega,Delta,Sigma,Zeta,Toxic,Crazy,Wild,"
          + "Silent,Shadow,Ghost,Frozen,Burning,Golden,Silver,Iron,Steel,Crystal,Pixel,Retro,Blue,Red,Green,Black,"
          + "White,Pink,Purple,Orange,Yellow,Lucky,Happy,Sleepy,Angry,Funny,Quick,Fast,Swift,Brave,Evil,Holy,Royal,"
          + "Rapid,Sneaky,Stealth,Mystic,Cosmic,Lunar,Solar,Stormy,Thunder,Blaze,Frost,Ender,Nether,Mini,Micro,Giga,"
          + "Big,Tiny,Lil,Old,Young,Fresh,Cool,Hot,Cold,Sweet,Salty,Spicy,Crispy,Fluffy,Dizzy,Lazy,Crafty,Noble,"
          + "Savage,Fierce,Mighty,Rusty,Shiny,Sunny,Cloudy,Rainy,Misty,Dusty,Gloomy,Grim,Pure,Prime,Elite,Rogue,"
          + "Feral,Primal,Atomic,Rocket,Magic,Secret,Hidden,Lost,Last,First,Final,Infinite,Eternal,Immortal,Phantom,"
          + "Nuclear,Electric,Magnetic,Frosty,Fiery,Icy,Smoky,Rough,Smooth,Sharp,Silky,Bitter,Grumpy,Sneezy,Jolly");

    private static final String[] SMALL_PREFIXES = split(
            "i,Its,Im,The,Mr,Mrs,Dr,Sir,Lord,King,Queen,Lil,Big,Not,Real,Just,Only,Iam,Xx,Yo,Hey,Ur,My,Your");

    private static final String[] TAGS = split(
            "YT,HD,LP,PvP,MC,GG,TV,XD,OP,Pro,HQ,FX,Yt,Lp,TTV,MCPE,Gaming,Plays,Official,Clan,Team,Kid,Boy,Girl,"
          + "Dev,Bot,Zocker,Mod,VIP,Rex,Max,Plus,Ultra,Prime");

    private static final String[] SPECIAL_NUMBERS = split(
            "00,01,07,10,11,12,13,21,23,24,42,77,88,99,100,123,321,360,777,1337,007,2k,3k,9000");

    private static final String[] ONSETS = split(
            "b,br,c,ch,cl,cr,d,dr,f,fl,fr,g,gl,gr,h,j,k,kl,kr,l,m,n,p,pl,pr,r,s,sh,sk,sl,sn,sp,st,str,t,th,tr,v,w,z,zy,qu");

    private static final String[] VOWELS = split("a,e,i,o,u,y,a,e,i,o,u,ai,ay,ea,ee,io,oo,ou,ia");

    private static final String[] CODAS = split(",,,,,n,r,l,s,x,k,t,m,d,ng,rn,rk,ck,sh,st,nk,lt,rd");

    private static final char[] ALPHANUM = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".toCharArray();

    private static String[] split(String csv) {
        // -1 = leere Eintraege behalten (wichtig fuer CODAS)
        return csv.split(",", -1);
    }

    public static boolean isValid(String name) {
        return name != null && VALID.matcher(name).matches();
    }

    /**
     * Erzeugt so lange neue Namen, bis einer gueltig ist und {@code isFree} true liefert.
     * Der Aufrufer legt fest, was "frei" bedeutet (nicht auf der Blacklist, nicht von einem Nick belegt).
     */
    public String generate(Predicate<String> isFree) {
        ThreadLocalRandom random = ThreadLocalRandom.current();

        for (int attempt = 0; attempt < 5000; attempt++) {
            String candidate = candidate(random);
            if (isValid(candidate) && isFree.test(candidate)) {
                return candidate;
            }
        }

        // Absoluter Notausgang (praktisch unerreichbar): zufaellige Zeichenkette, bis eine frei ist.
        while (true) {
            String candidate = fallback(random);
            if (isFree.test(candidate)) {
                return candidate;
            }
        }
    }

    public String generate() {
        return generate(name -> true);
    }

    // ------------------------------------------------------------------

    private String candidate(ThreadLocalRandom r) {
        String raw = switch (r.nextInt(14)) {
            case 0 -> word(r) + word(r);
            case 1 -> prefix(r) + word(r);
            case 2 -> prefix(r) + word(r) + number(r);
            case 3 -> word(r) + tag(r);
            case 4 -> syllables(r, 2 + r.nextInt(3));
            case 5 -> syllables(r, 2 + r.nextInt(2)) + number(r);
            case 6 -> r.nextBoolean() ? "x" + word(r) + "x" : "xX" + word(r) + "Xx";
            case 7 -> word(r) + "_" + word(r);
            case 8 -> pick(r, SMALL_PREFIXES) + word(r);
            case 9 -> word(r) + number(r);
            case 10 -> word(r) + (r.nextBoolean() ? "_" : "") + tag(r);
            case 11 -> prefix(r) + syllables(r, 2);
            case 12 -> word(r) + syllables(r, 1 + r.nextInt(2));
            default -> word(r) + word(r) + number(r);
        };
        return applyCase(applyLeet(raw, r), r);
    }

    private String fallback(ThreadLocalRandom r) {
        int length = 8 + r.nextInt(7); // 8..14
        StringBuilder sb = new StringBuilder(length);
        sb.append((char) ('a' + r.nextInt(26)));
        for (int i = 1; i < length; i++) {
            sb.append(ALPHANUM[r.nextInt(ALPHANUM.length)]);
        }
        return sb.toString();
    }

    private static String pick(ThreadLocalRandom r, String[] array) {
        return array[r.nextInt(array.length)];
    }

    private static String word(ThreadLocalRandom r) {
        return pick(r, WORDS);
    }

    private static String prefix(ThreadLocalRandom r) {
        return pick(r, PREFIXES);
    }

    private static String tag(ThreadLocalRandom r) {
        return pick(r, TAGS);
    }

    private static String number(ThreadLocalRandom r) {
        int type = r.nextInt(100);
        if (type < 40) {
            return String.valueOf(1 + r.nextInt(99));
        }
        if (type < 65) {
            return String.valueOf(1995 + r.nextInt(19)); // 1995..2013
        }
        if (type < 85) {
            return pick(r, SPECIAL_NUMBERS);
        }
        return String.valueOf(100 + r.nextInt(900));
    }

    private static String syllables(ThreadLocalRandom r, int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < count; i++) {
            sb.append(pick(r, ONSETS)).append(pick(r, VOWELS));
            if (i == count - 1 || r.nextInt(3) == 0) {
                sb.append(pick(r, CODAS));
            }
        }
        return capitalize(sb.toString());
    }

    private static String capitalize(String input) {
        if (input.isEmpty()) {
            return input;
        }
        return Character.toUpperCase(input.charAt(0)) + input.substring(1);
    }

    /** Ersetzt mit kleiner Wahrscheinlichkeit 1-3 Buchstaben durch Zahlen (a->4, e->3, i->1, o->0, s->5). */
    private static String applyLeet(String input, ThreadLocalRandom r) {
        if (r.nextInt(100) >= 14) {
            return input;
        }
        char[] chars = input.toCharArray();
        int budget = 1 + r.nextInt(3);
        for (int i = 0; i < chars.length && budget > 0; i++) {
            char replacement = switch (Character.toLowerCase(chars[i])) {
                case 'a' -> '4';
                case 'e' -> '3';
                case 'i' -> '1';
                case 'o' -> '0';
                case 's' -> '5';
                default -> (char) 0;
            };
            if (replacement != 0 && r.nextBoolean()) {
                chars[i] = replacement;
                budget--;
            }
        }
        return new String(chars);
    }

    /** Verteilt Gross-/Kleinschreibungs-Muster: normal, alles klein, ALLES GROSS, camelCase. */
    private static String applyCase(String input, ThreadLocalRandom r) {
        int style = r.nextInt(100);
        if (style < 18) {
            return input.toLowerCase(Locale.ROOT);
        }
        if (style < 24) {
            return input.toUpperCase(Locale.ROOT);
        }
        if (style < 34 && !input.isEmpty()) {
            return Character.toLowerCase(input.charAt(0)) + input.substring(1);
        }
        return input;
    }
}
