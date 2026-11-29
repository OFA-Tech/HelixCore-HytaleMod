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
