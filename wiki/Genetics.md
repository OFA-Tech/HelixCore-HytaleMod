# Genetics and races

`api.genetics()`

Only a character's DNA is stored. Their species, and everything their genes give, is worked out from it each time.

## Genes and alleles

A `Gene` has alleles. Each allele has a dominance and the contributions it gives while it shows. A character
carries two alleles per gene, one from each "parent".

- The more dominant allele shows. Equal ones show both, and so does every pair of a gene made `asCodominant()`.
- Because an allele gives ordinary [contributions](Powers-And-Traits), a gene can give abilities, traits, an
  energy, a weakness, eye colour or a species tag.

## Expression

Each gene of a character is `ACTIVE`, `DORMANT` or `SUPPRESSED`. Only active genes give anything.

- A gene made `startingDormant()` gives nothing and is hidden from the player until revealed (`reveal`).
- `express` changes the state for good; `expressFor` for a while.
- A `GeneTrigger` changes it while a condition holds: `atNight()`, `inSunlight()`, `healthBelow(0.3)`,
  `inZone(ids...)`. A wolf gene that is active only at night is a transformation with no extra code.

## Species

A `Species` is a set of tags. A character is the species matching the most of the tags their active genes give,
so a hybrid needs no special case: register a species with both tags.

## Races

A `Race` is a preset for a new character's DNA. For each gene it says:

| Mode | Meaning |
|---|---|
| `Fixed` | these two alleles |
| `Rolled` | drawn from weights, which is how rare alleles are handed out |
| `Chosen` | the player picks from options; the race page asks for each one after the race |

A new player is shown the race page on their first join. Picking a race only writes DNA.

## Changing DNA later

| Call | For |
|---|---|
| `mutate` | a serum, an altar, a blessing: rewrites a gene |
| `transmit` | a bite or a rite: passes alleles to another character and records the giver as sire |
| `heir` + `adopt` | a child of two characters: one random allele from each parent per gene |

The `TransmitAbility` kit turns `transmit` into an ability aimed at who the player looks at: see
[Actions and kits](Actions-And-Kits).

## In a pack

`genes`, `triggers`, `species` and `races` in a [data pack](Data-Packs).

## Mixed blood: hybrids, tribrids and beyond

Nothing has to be written for a hybrid to exist. A species is a rule over tags, and tags come from expressed
genes, so a player who carries a vampire's gene and a werewolf's gene has both tags and is both. They keep
everything of both bloodlines: what the genes give and what each species gives.

- **With no rule for the mix**, they are called by both names, joined: `Vampire-Werewolf`. Three bloodlines
  read `Vampire-Werewolf-Witch`.
- **A rule for the mix names it and says only how it differs.** Register a species over both tags and the same
  player is a `Hybrid`. Its `gives` are **added** to what the bloodlines give, and its `removes` are **taken
  away**. Nothing of the vampire or the werewolf is written again. The most particular rule names the
  character, so a `Tribrid` over three tags is the name where a `Hybrid` over two would also match, and the
  additions and removals of both rules apply.

```json
{"species": [
   {"id": "mymod:vampire",  "name": "Vampire",  "tags": ["vampire"],
    "gives": [{"trait": "mymod:sunburn", "value": 1}, {"ability": "mymod:mesmerise"}]},
   {"id": "mymod:werewolf", "name": "Werewolf", "tags": ["werewolf"]},
   {"id": "mymod:hybrid",   "name": "Hybrid",   "tags": ["vampire", "werewolf"],
    "gives":   [{"ability": "mymod:hybrid-bite"}, {"trait": "helixcore:strength", "value": 0.3}],
    "removes": ["mymod:sunburn"]},
   {"id": "mymod:tribrid",  "name": "Tribrid",  "tags": ["vampire", "werewolf", "witch"],
    "gives":   [{"ability": "mymod:dark-ritual"}]}]}
```

Here a hybrid has the vampire's mesmerise, everything a werewolf has, the hybrid's own bite and strength, and
does not burn in the sun. A tribrid has all of that and the dark ritual, and still does not burn, because the
hybrid rule also holds for them.

`removes` is a list of ids, and it takes the thing away **whatever gives it**: the species, a gene's allele, a
skill node, an item. An id is a trait's, an ability's, an energy's, a look's feature or a trail's effect. So a
weakness that comes from the vampire gene itself is removed the same way as one the species gives. It lasts
for as long as the player is of that species.

An addon can register a species over tags from two other mods (`kryptonian` and `viltrumite`, say) without
either mod knowing of it, adding to and trimming what the two give.

From code the same is `new Species(id, name, tags, gives, removes)`, and anything can remove for itself with
`api.powers().suppress(player, source, ids)`.

The signal `species:<id>` fires when a player becomes a species, for a quest that asks for a hybrid. For a
blend with no rule, the id is the ids joined with `+`.

### How a character comes to be mixed

- **Born of it**: with `"mixedRaces": 2` in a pack (3 for tribrids), the race page offers "Add another
  bloodline" before the last step. Each race is rolled as a parent would be and the child takes an allele of
  each gene from each side; a gene only one race carries comes whole from that race, so both bloodlines are
  there. From code: `api.genetics().assignMixed(player, List.of("mymod:vampire", "mymod:werewolf"), choices)`
  and `api.genetics().mixing(2)`.
- **Made one later**: a bite or a rite that gives a gene (`transmit`, `mutate`) adds a bloodline to a living
  character, and their species changes at once.
- **Born of two players**: `heir(mother, father)` mixes two characters' own DNA.

Whether a mixed character shows a bloodline depends on the genes as always: a recessive allele from one
parent can lie hidden, and a dormant gene waits for its trigger. A hybrid whose wolf blood sleeps until the
first full moon is a dormant gene, and their species changes the night it wakes.

### Weaker or stronger mixes

Whether mixed blood is a price or a prize is yours to say. Besides `gives` and `removes`, a species can carry
`scales`: a factor for a trait's total, by trait id, with `*` for every trait not named.

```json
{"id": "mymod:hybrid", "name": "Hybrid", "tags": ["vampire", "werewolf"],
 "scales": {"*": 0.5, "mymod:fury": 2}}
```

That hybrid has half of every trait and twice the fury. A factor applies to the trait's whole total for the
player, whatever gives it, an item's bonus included. Factors of several species a player is of multiply.
From code: the sixth argument of `new Species(...)`, or `api.powers().scale(player, source, factors)`.

## Rolling a gene again

`new Action.Reroll("mymod:magic")` rolls one gene of the player again, with the weights their race rolls it
with for a new character: a new grimoire, another magic. Sell it in a shop or give it from a quest. Nothing
happens for a gene the race fixes or lets the player choose, or for a character of mixed heritage. Pack:
`{"do": "reroll", "gene": "mymod:magic"}`.
