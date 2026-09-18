# GraphQL Schema

The GraphQL schema of the Web API is created from the domain entity types.

The [query guide](query-guide.md) depends on this specification: a change that clients can observe is made to the guide in the same commit.

Entity type `E` is queryable if all of the following hold:
* `E` is persistent or synthetic.
* Introspection is allowed for `E`.

For each queryable entity type `E`, the schema contains:
* Root entity type `E` -- an object type that directly corresponds to the entity type.
  Its structure directly reflects that of the entity type.
* Root field whose type is `[E]`.

## Value Types

The field for a property of a value type has a scalar type, which determines the input values that denote its values, and the output values that represent them in a response.
`String`, `Boolean` and `Int` are built-in scalar types of GraphQL; the others are defined by TG.

An input value is written either in the GraphQL document, or in the JSON of the request, as the value of a variable.
Input values are of the following kinds:

| Kind | In the GraphQL document | In JSON |
|------|-------------------------|---------|
| String | [String Value](https://spec.graphql.org/October2021/#sec-String-Value), e.g. `"abc"` | String, e.g. `"abc"` |
| Boolean | [Boolean Value](https://spec.graphql.org/October2021/#sec-Boolean-Value): `true` or `false` | `true` or `false` |
| Number | [Int Value](https://spec.graphql.org/October2021/#sec-Int-Value) or [Float Value](https://spec.graphql.org/October2021/#sec-Float-Value), e.g. `42` or `4.2` | Number, e.g. `42` or `4.2` |
| Integer | Int Value, e.g. `42` | Number whose value is an integer, e.g. `42` or `42.0` |

An output value is a JSON value in the response.

| Property type | GraphQL type | Input values | Output values |
|---------------|--------------|--------------|---------------|
| `String` | `String` | Strings. | JSON strings. |
| `boolean` | `Boolean` | Booleans. | JSON booleans. |
| `Integer` | `Int` | Integers in the 32-bit range. | JSON numbers. |
| `Long` | `Long` | Integers in the 64-bit range. | JSON numbers. |
| `BigDecimal` | `BigDecimal` | Numbers. | JSON numbers. |
| `Money` | `Money` | Numbers, the amount. | JSON numbers, the amount. |
| `Date` | `Date` | Strings and integers, see [Dates](#dates). | JSON objects, see [Dates](#dates). |
| `Hyperlink` | `Hyperlink` | None. | JSON strings, the hyperlink. |
| `Colour` | `Colour` | None. | JSON strings, `#` followed by the hexadecimal colour value, e.g. `#FF0000`. |

### Dates

A `Date` input value is one of the following:
* String of the form `yyyy[-MM[-dd[ HH[:mm[:ss[.SSS]]]]]]`, e.g. `"2025-03-15 14:30"`. 
  The omitted fields of a string take their least values, so that a string denotes an instant: `"2025-03"` is `2025-03-01 00:00:00.000`.
* Integer of the form `yyyyMMdd`, e.g. `20250315`.

A `Date` output value is a JSON object with two fields:
* `value` -- a JSON string, the date-time of the form `yyyy-MM-dd HH:mm:ss.SSS`, followed by its offset from UTC: `Z` for none, otherwise `+HH:mm` or `-HH:mm`.
* `millis` -- a JSON number, the number of milliseconds since the epoch.

E.g., `{ "value": "2025-03-15 14:30:00.000+10:00", "millis": 1742013000000 }`.

Input and output values are in the time zone of the request.
An input value that does not exist in this time zone, because a daylight saving transition skips it, is rejected; one that occurs twice denotes the earlier instant.

## Entity Type Introspection

TG defines a GraphQL object type named `_EntityType` which represents the domain schema, enabling expressive introspection queries on entity types.
Root field `_entityType` returns it.

Introspection covers all entity types in the schema.
It is specified in [Entity Type Introspection](entity-type-introspection.md).
