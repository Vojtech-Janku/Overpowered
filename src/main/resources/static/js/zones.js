// The time zone field: type a city, a country or an offset, and pick from what fits.
import { el } from "/js/ui.js";

/** What people also type for a country: another name, or a big city that has no time zone named after it. */
const ALSO = {
  AT: "Graz Linz Salzburg Innsbruck",
  CH: "Geneva Basel Bern Lausanne",
  CZ: "Czech Republic Brno Ostrava Plzen Olomouc Liberec",
  DE: "Munich Hamburg Frankfurt Cologne Dresden",
  FR: "Lyon Marseille Nice",
  GB: "UK England Scotland Wales Edinburgh Manchester",
  IT: "Milan Naples Florence Venice",
  NL: "Holland Rotterdam",
  PL: "Krakow Wroclaw Gdansk",
  SK: "Kosice",
  US: "USA America",
};

const plain = (text) => text.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().replace(/[^a-z0-9]+/g, " ").trim();
const cityOf = (zone) => zone.split("/").at(-1).replaceAll("_", " ");
const formatIn = (zone, options) => new Intl.DateTimeFormat("en", { timeZone: zone, ...options });

/** Now, such as "GMT+1"; null for a zone this browser doesn't know. */
function offsetOf(zone) {
  try {
    return formatIn(zone, { timeZoneName: "shortOffset" }).formatToParts()
      .find((part) => part.type === "timeZoneName").value.replace(/^GMT[+-]0$/, "GMT");
  } catch {
    return null;
  }
}

let places;

function allPlaces() {
  const names = new Intl.DisplayNames("en", { type: "region" });
  places ??= TABLE.split("\n").flatMap((line) => {
    const [code, ...zones] = line.split(" ");
    const country = names.of(code);
    return zones.map((zone) => {
      const city = cityOf(zone);
      return { zone, city, country, cityWords: plain(city), words: plain(`${city} ${country} ${ALSO[code] ?? ""}`) };
    });
  });
  return places;
}

/** The place of a zone. A browser can call it by an older name: Asia/Calcutta is Kolkata's. */
function placeOf(zone) {
  const known = allPlaces().find((place) => place.zone === zone);
  if (known) return known;
  const nameOf = (id) => {
    try { return formatIn(id).resolvedOptions().timeZone; } catch { return null; }
  };
  const name = nameOf(zone);
  return (name && allPlaces().find((place) => nameOf(place.zone) === name)) ?? { zone, city: cityOf(zone) };
}

const nameOf = ({ city, country }) => (country && country !== city ? `${city}, ${country}` : city);

/** The zone of this device. */
export const deviceZone = () => formatIn(undefined).resolvedOptions().timeZone;
export const cityOfZone = (zone) => placeOf(zone).city;
export const sameZone = (one, other) => placeOf(one).zone === placeOf(other).zone;

/** The places that fit what was typed, those whose city starts with it first. */
function placesFor(query) {
  const known = (list) => list.map((place) => ({ ...place, offset: offsetOf(place.zone) })).filter((place) => place.offset);
  const byOffset = query.trim().match(/^(?:(?:gmt|utc)\s*[+\-−]?|(?:gmt|utc)?\s*([+\-−])\s*(\d{1,2})(?::?(\d{2}))?)$/i);
  if (byOffset) {
    const [, sign, hours, minutes] = byOffset;
    const wanted = Number(hours ?? 0) || Number(minutes ?? 0)
      ? `GMT${sign === "+" ? "+" : "-"}${Number(hours)}${Number(minutes ?? 0) ? `:${minutes}` : ""}` : "GMT";
    return known(allPlaces()).filter(({ offset }) =>
      offset === wanted || (wanted !== "GMT" && !minutes && offset.startsWith(`${wanted}:`)));
  }
  const text = plain(query);
  if (!text) return [];
  const has = (words, typed) => ` ${words}`.includes(` ${typed}`);
  const rank = ({ cityWords }) => (cityWords.startsWith(text) ? 0 : has(cityWords, text) ? 1 : 2);
  return known(allPlaces().filter((place) => text.split(" ").every((word) => has(place.words, word)))
    .sort((a, b) => rank(a) - rank(b)));
}

/**
 * Makes {@code input} a field that finds a time zone. {@code box} opens under it with a list and a
 * line for when nothing fits. Leaving without a choice keeps the zone it had. Returns the value,
 * which can be set; {@code onChange} runs after each change.
 */
export function zoneField(input, box, onChange) {
  const list = box.querySelector("[role=listbox]");
  const nothing = box.querySelector("[role=status]");
  let zone;
  let found = [];
  let marked = 0;

  function close() {
    box.hidden = true;
    input.ariaExpanded = "false";
    input.removeAttribute("aria-activedescendant");
    list.replaceChildren();
    input.value = zone ? [nameOf(placeOf(zone)), offsetOf(zone)].filter(Boolean).join(", ") : "";
  }

  function set(value) {
    zone = value;
    close();
    onChange?.(zone);
  }

  function mark(index, scroll = true) {
    marked = Math.max(0, Math.min(index, found.length - 1));
    [...list.children].forEach((option, i) => { option.ariaSelected = String(i === marked); });
    input.setAttribute("aria-activedescendant", list.children[marked].id);
    if (scroll) list.children[marked].scrollIntoView({ block: "nearest" });
  }

  function search() {
    found = placesFor(input.value);
    list.replaceChildren(...found.map((place, i) =>
      el("li", { role: "option", id: `${list.id}-${i}`, onmousemove: () => mark(i, false), onclick: () => set(place.zone) },
        el("span", {}, nameOf(place)), el("span", { className: "offset" }, place.offset))));
    list.hidden = !found.length;
    nothing.hidden = found.length > 0;
    box.hidden = !input.value.trim();
    input.ariaExpanded = String(!box.hidden);
    if (found.length) mark(0);
    box.scrollIntoView({ block: "nearest" });
  }

  input.addEventListener("input", search);
  // The whole text is marked, so typing replaces it.
  input.addEventListener("click", () => { if (box.hidden) input.select(); });
  input.addEventListener("blur", close);
  // A tap on the list must not take the focus from the field, which would close the list first.
  box.addEventListener("mousedown", (event) => event.preventDefault());
  input.addEventListener("keydown", (event) => {
    if (box.hidden) return;
    if (event.key === "Escape") close();
    else if (event.key === "Enter") { if (found.length) set(found[marked].zone); }
    else if (event.key === "ArrowDown" && found.length) mark(marked + 1);
    else if (event.key === "ArrowUp" && found.length) mark(marked - 1);
    else return;
    event.preventDefault();
  });

  return { get value() { return zone; }, set value(value) { set(value); } };
}

// Each country with its time zones, from zone.tab of the tz database (public domain).
const TABLE = `AD Europe/Andorra
AE Asia/Dubai
AF Asia/Kabul
AG America/Antigua
AI America/Anguilla
AL Europe/Tirane
AM Asia/Yerevan
AO Africa/Luanda
AQ Antarctica/McMurdo Antarctica/Casey Antarctica/Davis Antarctica/DumontDUrville Antarctica/Mawson Antarctica/Palmer Antarctica/Rothera Antarctica/Syowa Antarctica/Troll Antarctica/Vostok
AR America/Argentina/Buenos_Aires America/Argentina/Cordoba America/Argentina/Salta America/Argentina/Jujuy America/Argentina/Tucuman America/Argentina/Catamarca America/Argentina/La_Rioja America/Argentina/San_Juan America/Argentina/Mendoza America/Argentina/San_Luis America/Argentina/Rio_Gallegos America/Argentina/Ushuaia
AS Pacific/Pago_Pago
AT Europe/Vienna
AU Australia/Lord_Howe Antarctica/Macquarie Australia/Hobart Australia/Melbourne Australia/Sydney Australia/Broken_Hill Australia/Brisbane Australia/Lindeman Australia/Adelaide Australia/Darwin Australia/Perth Australia/Eucla
AW America/Aruba
AX Europe/Mariehamn
AZ Asia/Baku
BA Europe/Sarajevo
BB America/Barbados
BD Asia/Dhaka
BE Europe/Brussels
BF Africa/Ouagadougou
BG Europe/Sofia
BH Asia/Bahrain
BI Africa/Bujumbura
BJ Africa/Porto-Novo
BL America/St_Barthelemy
BM Atlantic/Bermuda
BN Asia/Brunei
BO America/La_Paz
BQ America/Kralendijk
BR America/Noronha America/Belem America/Fortaleza America/Recife America/Araguaina America/Maceio America/Bahia America/Sao_Paulo America/Campo_Grande America/Cuiaba America/Santarem America/Porto_Velho America/Boa_Vista America/Manaus America/Eirunepe America/Rio_Branco
BS America/Nassau
BT Asia/Thimphu
BW Africa/Gaborone
BY Europe/Minsk
BZ America/Belize
CA America/St_Johns America/Halifax America/Glace_Bay America/Moncton America/Goose_Bay America/Blanc-Sablon America/Toronto America/Iqaluit America/Atikokan America/Winnipeg America/Resolute America/Rankin_Inlet America/Regina America/Swift_Current America/Edmonton America/Cambridge_Bay America/Inuvik America/Vancouver America/Creston America/Dawson_Creek America/Fort_Nelson America/Whitehorse America/Dawson
CC Indian/Cocos
CD Africa/Kinshasa Africa/Lubumbashi
CF Africa/Bangui
CG Africa/Brazzaville
CH Europe/Zurich
CI Africa/Abidjan
CK Pacific/Rarotonga
CL America/Santiago America/Coyhaique America/Punta_Arenas Pacific/Easter
CM Africa/Douala
CN Asia/Shanghai Asia/Urumqi
CO America/Bogota
CR America/Costa_Rica
CU America/Havana
CV Atlantic/Cape_Verde
CW America/Curacao
CX Indian/Christmas
CY Asia/Nicosia Asia/Famagusta
CZ Europe/Prague
DE Europe/Berlin Europe/Busingen
DJ Africa/Djibouti
DK Europe/Copenhagen
DM America/Dominica
DO America/Santo_Domingo
DZ Africa/Algiers
EC America/Guayaquil Pacific/Galapagos
EE Europe/Tallinn
EG Africa/Cairo
EH Africa/El_Aaiun
ER Africa/Asmara
ES Europe/Madrid Africa/Ceuta Atlantic/Canary
ET Africa/Addis_Ababa
FI Europe/Helsinki
FJ Pacific/Fiji
FK Atlantic/Stanley
FM Pacific/Chuuk Pacific/Pohnpei Pacific/Kosrae
FO Atlantic/Faroe
FR Europe/Paris
GA Africa/Libreville
GB Europe/London
GD America/Grenada
GE Asia/Tbilisi
GF America/Cayenne
GG Europe/Guernsey
GH Africa/Accra
GI Europe/Gibraltar
GL America/Nuuk America/Danmarkshavn America/Scoresbysund America/Thule
GM Africa/Banjul
GN Africa/Conakry
GP America/Guadeloupe
GQ Africa/Malabo
GR Europe/Athens
GS Atlantic/South_Georgia
GT America/Guatemala
GU Pacific/Guam
GW Africa/Bissau
GY America/Guyana
HK Asia/Hong_Kong
HN America/Tegucigalpa
HR Europe/Zagreb
HT America/Port-au-Prince
HU Europe/Budapest
ID Asia/Jakarta Asia/Pontianak Asia/Makassar Asia/Jayapura
IE Europe/Dublin
IL Asia/Jerusalem
IM Europe/Isle_of_Man
IN Asia/Kolkata
IO Indian/Chagos
IQ Asia/Baghdad
IR Asia/Tehran
IS Atlantic/Reykjavik
IT Europe/Rome
JE Europe/Jersey
JM America/Jamaica
JO Asia/Amman
JP Asia/Tokyo
KE Africa/Nairobi
KG Asia/Bishkek
KH Asia/Phnom_Penh
KI Pacific/Tarawa Pacific/Kanton Pacific/Kiritimati
KM Indian/Comoro
KN America/St_Kitts
KP Asia/Pyongyang
KR Asia/Seoul
KW Asia/Kuwait
KY America/Cayman
KZ Asia/Almaty Asia/Qyzylorda Asia/Qostanay Asia/Aqtobe Asia/Aqtau Asia/Atyrau Asia/Oral
LA Asia/Vientiane
LB Asia/Beirut
LC America/St_Lucia
LI Europe/Vaduz
LK Asia/Colombo
LR Africa/Monrovia
LS Africa/Maseru
LT Europe/Vilnius
LU Europe/Luxembourg
LV Europe/Riga
LY Africa/Tripoli
MA Africa/Casablanca
MC Europe/Monaco
MD Europe/Chisinau
ME Europe/Podgorica
MF America/Marigot
MG Indian/Antananarivo
MH Pacific/Majuro Pacific/Kwajalein
MK Europe/Skopje
ML Africa/Bamako
MM Asia/Yangon
MN Asia/Ulaanbaatar Asia/Hovd
MO Asia/Macau
MP Pacific/Saipan
MQ America/Martinique
MR Africa/Nouakchott
MS America/Montserrat
MT Europe/Malta
MU Indian/Mauritius
MV Indian/Maldives
MW Africa/Blantyre
MX America/Mexico_City America/Cancun America/Merida America/Monterrey America/Matamoros America/Chihuahua America/Ciudad_Juarez America/Ojinaga America/Mazatlan America/Bahia_Banderas America/Hermosillo America/Tijuana
MY Asia/Kuala_Lumpur Asia/Kuching
MZ Africa/Maputo
NA Africa/Windhoek
NC Pacific/Noumea
NE Africa/Niamey
NF Pacific/Norfolk
NG Africa/Lagos
NI America/Managua
NL Europe/Amsterdam
NO Europe/Oslo
NP Asia/Kathmandu
NR Pacific/Nauru
NU Pacific/Niue
NZ Pacific/Auckland Pacific/Chatham
OM Asia/Muscat
PA America/Panama
PE America/Lima
PF Pacific/Tahiti Pacific/Marquesas Pacific/Gambier
PG Pacific/Port_Moresby Pacific/Bougainville
PH Asia/Manila
PK Asia/Karachi
PL Europe/Warsaw
PM America/Miquelon
PN Pacific/Pitcairn
PR America/Puerto_Rico
PS Asia/Gaza Asia/Hebron
PT Europe/Lisbon Atlantic/Madeira Atlantic/Azores
PW Pacific/Palau
PY America/Asuncion
QA Asia/Qatar
RE Indian/Reunion
RO Europe/Bucharest
RS Europe/Belgrade
RU Europe/Kaliningrad Europe/Moscow Europe/Kirov Europe/Volgograd Europe/Astrakhan Europe/Saratov Europe/Ulyanovsk Europe/Samara Asia/Yekaterinburg Asia/Omsk Asia/Novosibirsk Asia/Barnaul Asia/Tomsk Asia/Novokuznetsk Asia/Krasnoyarsk Asia/Irkutsk Asia/Chita Asia/Yakutsk Asia/Khandyga Asia/Vladivostok Asia/Ust-Nera Asia/Magadan Asia/Sakhalin Asia/Srednekolymsk Asia/Kamchatka Asia/Anadyr
RW Africa/Kigali
SA Asia/Riyadh
SB Pacific/Guadalcanal
SC Indian/Mahe
SD Africa/Khartoum
SE Europe/Stockholm
SG Asia/Singapore
SH Atlantic/St_Helena
SI Europe/Ljubljana
SJ Arctic/Longyearbyen
SK Europe/Bratislava
SL Africa/Freetown
SM Europe/San_Marino
SN Africa/Dakar
SO Africa/Mogadishu
SR America/Paramaribo
SS Africa/Juba
ST Africa/Sao_Tome
SV America/El_Salvador
SX America/Lower_Princes
SY Asia/Damascus
SZ Africa/Mbabane
TC America/Grand_Turk
TD Africa/Ndjamena
TF Indian/Kerguelen
TG Africa/Lome
TH Asia/Bangkok
TJ Asia/Dushanbe
TK Pacific/Fakaofo
TL Asia/Dili
TM Asia/Ashgabat
TN Africa/Tunis
TO Pacific/Tongatapu
TR Europe/Istanbul
TT America/Port_of_Spain
TV Pacific/Funafuti
TW Asia/Taipei
TZ Africa/Dar_es_Salaam
UA Europe/Simferopol Europe/Kyiv
UG Africa/Kampala
UM Pacific/Midway Pacific/Wake
US America/New_York America/Detroit America/Kentucky/Louisville America/Kentucky/Monticello America/Indiana/Indianapolis America/Indiana/Vincennes America/Indiana/Winamac America/Indiana/Marengo America/Indiana/Petersburg America/Indiana/Vevay America/Chicago America/Indiana/Tell_City America/Indiana/Knox America/Menominee America/North_Dakota/Center America/North_Dakota/New_Salem America/North_Dakota/Beulah America/Denver America/Boise America/Phoenix America/Los_Angeles America/Anchorage America/Juneau America/Sitka America/Metlakatla America/Yakutat America/Nome America/Adak Pacific/Honolulu
UY America/Montevideo
UZ Asia/Samarkand Asia/Tashkent
VA Europe/Vatican
VC America/St_Vincent
VE America/Caracas
VG America/Tortola
VI America/St_Thomas
VN Asia/Ho_Chi_Minh
VU Pacific/Efate
WF Pacific/Wallis
WS Pacific/Apia
YE Asia/Aden
YT Indian/Mayotte
ZA Africa/Johannesburg
ZM Africa/Lusaka
ZW Africa/Harare`;
