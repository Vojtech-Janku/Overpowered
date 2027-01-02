// Every player-facing string of the pages lives here, so the tone can be edited without
// touching any logic. These are plain placeholders for the owner to rewrite.
//
// `errors` maps an HTTP status to the page's own line for it. A status without a line shows
// the server's problem detail instead (see messageFor in ui.js).
//
// Names and texts of classes, bosses, missions and items come from the API, not from here.

// The same on the login and the register page. The button's words are Google's own.
const google = {
  google: "Continue with Google",
  or: "or",
};

export const copy = {
  places: {
    dungeon: "Dungeon",
    auraFarm: "Aura Farm",
    agora: "Agora",
    monastery: "Monastery",
    label: "Places",
    // Read out after "Monastery" when a fall is waiting; on screen it is a small dot.
    fallen: "a fall to reflect on",
    // Read out after "Aura Farm" when there is news among the wagers; on screen it is a small dot.
    news: "a new wager or one that is over",
    // Read out after "Agora" before the player's day 3; on screen it is a small lock.
    locked: "not open yet",
  },
  header: {
    brand: "Overpowered",
    aura: "Aura",
    gold: "Gold",
    // The person in the corner; on screen it is only an icon.
    account: "Settings",
    // Read out after "Settings" while the player has no email; on screen it is a small dot.
    addEmail: "add your email",
  },
  // Over the blurred page, after every 20 minutes of a day spent on the site. The title is only read out.
  screenTime: {
    title: "Time on this site",
    // Two sentences, each on a line of its own.
    text: (minutes) => [
      `You have spent ${minutes} minutes on this site today.`,
      "Shouldn't you be aura farming in the real world?",
    ],
    close: "Yes",
  },
  common: {
    loadFailed: "Could not load this place. Reload the page.",
    // fetch() failed without any answer. Completions are safe to repeat: they never count twice.
    connectionLost: "Connection lost. Try again.",
  },
  difficulty: {
    legend: "Difficulty",
    EASY: "Easy",
    MEDIUM: "Medium",
    HARD: "Hard",
  },
  // The stat codes as the player sees them. Full names come from GET /api/me/status.
  statLegend: "Stats",
  // What each stat stands for, shown in the stats box behind the "?". From the design document.
  statInfo: {
    STR: { name: "Strength", text: "Physical strength and body ability: to do, not to be." },
    INT: { name: "Intelligence", text: "Analysing and solving problems. The rational. Brain muscles." },
    CHA: { name: "Charisma", text: "Social abilities and soft skills. Emotional intelligence. When you finish something, your Charisma makes the whole guild hit the boss harder the next day, and even more the more of you were active." },
    DEX: { name: "Dexterity", text: "Refined, precise acts, creation and craftsmanship, art." },
    TEN: { name: "Tenacity", text: "The physical and mental ability to overcome hardship: constitution and willpower in one. The longer a habit's streak, the harder it hits the boss, and Tenacity raises how far that goes." },
  },
  // The "?" by a stat list or picker, and the box it opens.
  statHelp: { button: "What the stats mean", title: "What the stats mean" },
  // The same box about Aura, behind the "?" by the player's own on the Aura Farm. The amounts and
  // the daily limits come from the server.
  auraHelp: {
    button: "What Aura is",
    title: "Aura",
    what: "Your standing: a status more than a strength. You can't claim it, only earn it, and the more you have, the more your avatar shows it.",
    earned: "What earns it",
    lost: "What costs it",
    amount: (amounts, percent) => `${amounts[0] < 0 ? "−" : "+"}${amounts.map(Math.abs).join(" / ")}${percent ? "%" : ""}`,
    rules: {
      BOSS_DEFEATED: () => "Beating the guild's boss, if you landed a hit on it",
      PERFECT_DAY: () => "A perfect day: every habit of the day done",
      HABIT_GOAL: () => "A habit's goal met for the week or month",
      QUESTLINE: () => "A questline finished on a later day than it started",
      WAGER: (perDay) => `A wager won: easy, medium or hard. The first ${perDay} wins of the day count`,
      MISSION: () => "Today's mission",
      ATONEMENT: () => "A reflection in the Monastery after a fall, out of what the fall took",
      FLEX: (perDay) => `A flex. The first ${perDay} flexes of the day count`,
      KUDOS: () => "Each kudos on a flex that earned Aura",
      PRACTICE: () => "The day's first exercise in the Monastery",
      QUESTLINE_FAILED: () => "A failed questline",
      MISSED_DAY: () => "A fall, out of the Aura you have: a day with habits to do and none of them done. Missed days in a row are one fall",
    },
  },
  days: {
    legend: "Days",
    short: { MONDAY: "Mo", TUESDAY: "Tu", WEDNESDAY: "We", THURSDAY: "Th", FRIDAY: "Fr", SATURDAY: "Sa", SUNDAY: "Su" },
    full: {
      MONDAY: "Monday", TUESDAY: "Tuesday", WEDNESDAY: "Wednesday", THURSDAY: "Thursday", FRIDAY: "Friday",
      SATURDAY: "Saturday", SUNDAY: "Sunday",
    },
    weekdays: "Weekdays",
    weekend: "Weekend",
    everyDay: "Every day",
    none: "Pick at least one day.",
  },
  goals: {
    label: "How often",
    days: "On these days",
    WEEK: "Times a week",
    MONTH: "Times a month",
    times: "Times",
    short: (times, per) => (per === "WEEK" ? `${times}× a week` : `${times}× a month`),
    progress: (done, times, per) => `${done} of ${times} this ${per === "WEEK" ? "week" : "month"}`,
    met: "goal met",
    streak: { WEEK: (n) => `${n}-week streak`, MONTH: (n) => `${n}-month streak` },
  },
  reward: {
    xp: (amount, stat) => `+${amount} ${stat}`,
    aura: (amount) => `${amount > 0 ? "+" : ""}${amount} Aura`,
    gold: (amount) => `+${amount} gold`,
    damage: (amount, fromStreak) => `${amount} damage${fromStreak ? ` (${fromStreak} from the streak)` : ""}`,
    // On the boss, under the number of the hit.
    fromStreak: (amount) => `+${amount} streak`,
    killingBlow: "killing blow",
    separator: " · ",
    // A completion the server recorded but did not pay (the daily quest limit).
    nothing: "Done. Nothing paid this time.",
  },
  // The card about what a beaten boss left behind, and the same line by the item in the Agora.
  loot: {
    droppedBy: (boss) => `Dropped by ${boss}`,
    equip: "Put it on",
    later: "Later",
  },
  // Each class's skill, by the code the API sends.
  skills: {
    DEVASTATING_BLOW: "Devastating Blow",
    ASTRAL_BOLT: "Astral Bolt",
    INSPIRING_SHOUT: "Inspiring Shout",
  },
  time: {
    justNow: "just now",
    minutes: (n) => `${n} min ago`,
    hours: (n) => `${n} h ago`,
  },
  login: {
    title: "Overpowered",
    username: "Nickname",
    password: "Password",
    button: "Log in",
    newPlayer: "New player?",
    register: "Register",
    wrongPassword: "Wrong nickname or password.",
    // The same two where the server can send email.
    usernameOrEmail: "Nickname or email",
    wrongPasswordOrEmail: "Wrong login or password. An email works once you have confirmed it.",
    loggedOut: "Logged out.",
    registered: "Registered. Log in to begin.",
    // Beside "Password".
    forgot: "Forgot it?",
    ...google,
    // Back from Google with the email of a player who hasn't connected it.
    googleIsPlayer: "Your Google email already has a player.\nLog in, then connect Google in the settings.",
    googleFailed: "Google did not log you in. Try again.",
  },
  reset: {
    title: "Overpowered",
    player: "Nickname or email",
    playerHint: "A link to set a new password goes to the email of your player.",
    ask: "Send the link",
    asked: "If that player has an email, a link is on its way. It works for an hour.",
    noEmail: "Ask whoever runs this server for a link to set a new password.",
    password: "New password",
    passwordRepeat: "Repeat new password",
    passwordMismatch: "The two passwords are not the same.",
    set: "Set the password",
    login: "Log in",
    failed: (status) => `That did not work (${status}).`,
    errors: {
      400: "The password must have 8 to 72 characters.",
      410: "This link does not work any more.",
    },
  },
  confirmEmail: {
    title: "Overpowered",
    button: "Confirm my email",
    confirmed: "Email confirmed.",
    on: "Go on",
    errors: {
      409: "Another player already has this email, and it can belong to only one.",
      410: "This link does not work any more. You can get a new one in your settings.",
    },
  },
  register: {
    title: "Overpowered",
    username: "Nickname",
    usernameHint: "The name your friends see.",
    // Shown only to a player who types something else.
    usernameRule: "3 to 32 characters: letters, digits, dots, dashes and underscores. No spaces.",
    password: "Password",
    show: "Show",
    hide: "Hide",
    showLabel: "Show password",
    hideLabel: "Hide password",
    // Only where the server can send email.
    email: "Email",
    emailHint: "For a forgotten password. Only you see it.",
    emailWrong: "That is not an email address.",
    classLegend: "Class",
    // Under the three figures until one is picked; then the class's own words.
    classPick: "Pick one to read about it.",
    mainStat: "Main stat",
    ...google,
    // For a new player who has just come from Google.
    googleAccount: (email) => `Signed in with Google${email ? ` as ${email}` : ""}`,
    button: "Register",
    already: "Already a player?",
    login: "Log in",
    // Goes on after "Log in", for a player who hasn't connected Google yet.
    googleAlready: "then connect Google in the settings.",
    failed: (status) => `Registration failed (${status}).`,
    classesFailed: (status) => `Could not load the classes (${status}).`,
    errors: {
      409: "That nickname is taken.",
    },
  },
  // The page behind the person in the top bar.
  // The settings, behind the person in the top bar.
  account: {
    title: "Settings",
    userAccount: "User account",
    preferences: "Preferences",
    save: "Save",
    nickname: "Nickname",
    newNickname: "New nickname",
    nicknameHint: "3 to 32 characters: letters, digits, dots, dashes and underscores. No spaces.",
    nicknameChanged: "Nickname changed.",
    nicknameErrors: {
      409: "That nickname is taken.",
    },
    email: "Email",
    emailNote: "For logging in and a forgotten password. No other player sees it.",
    // Beside "Email" while there is none, or one that waits to be confirmed.
    emailNone: "None yet",
    emailWaiting: "Not confirmed yet",
    emailPending: (email) => `Open the link sent to ${email} to confirm it.`,
    newEmail: "New email",
    yourPassword: "Your password",
    emailSend: "Send the link",
    emailRemove: "Remove",
    // For a player who registered through Google.
    emailNeedsPassword: "To change it, set a password first.",
    emailErrors: {
      400: "That is not an email address.",
      403: "That is not your password.",
      429: "That address got too many emails. Try again in an hour.",
    },
    password: "Password",
    currentPassword: "Current password",
    newPassword: "New password",
    passwordRepeat: "Repeat new password",
    passwordMismatch: "The two passwords are not the same.",
    passwordChange: "Change the password",
    passwordChanged: "Password changed. Your other devices are logged out.",
    passwordErrors: {
      400: "The password must have 8 to 72 characters.",
      403: "That is not your password.",
    },
    // For a player who registered through Google.
    passwordNone: "You log in with Google, so you have none.",
    passwordLink: "Email me a link to set one",
    passwordLinkSent: (email) => `A link is on its way to ${email}. It works for an hour.`,
    google: "Google",
    googleNote: "Log in with one tap.",
    googleOn: "Connected",
    googleOff: "Not connected",
    googleConnect: "Connect Google",
    googleDisconnect: "Disconnect",
    googleNeedsPassword: "To disconnect it, set a password first.",
    // Back from Google.
    googleBack: {
      connected: "Google connected.",
      taken: "Another player has that Google account.",
      failed: "Google did not answer. Try again.",
    },
    googleErrors: {
      403: "That is not your password.",
    },
    day: "End of the day",
    dayNote: "For everything daily: habits, streaks, the mission. A change starts with your next day.",
    dayEndsAt: "My day ends at",
    timezone: "Time zone",
    zoneNone: "Nothing found. Try the country, or an offset like GMT+1.",
    zoneDevice: (city) => `This device is in ${city}. Use that.`,
    dayChanged: "Saved. It starts with your next day.",
    wallBell: "Bell at the wall",
    wallBellNote: "Rings softly when the three minutes are over.",
    logout: "Log out",
  },
  dungeon: {
    title: "Dungeon",
    subtitle: "Where the work is done.",
    mission: "Today's mission",
    missionKind: { KNOW: "Know", SKILL: "Skill", EXPERIENCE: "Experience", FEAT: "Feat", CONNECTION: "Connection" },
    missionDone: "Done",
    missionDoneLabel: "Complete today's mission",
    missionCompleted: "Completed",
    today: "Today's habits",
    noHabitsToday: "No habits due today.",
    completeLabel: (title) => `Complete ${title}`,
    tapLabel: (title, taps) => `Count ${title} (${taps} today)`,
    done: "Done",
    failed: "Failed",
    dayOver: "That day is over.",
    streak: (days) => `${days}-day streak`,
    quests: "Quests",
    noQuests: "No open quests.",
    questDone: "Done",
    questDoneLabel: (title) => `Complete ${title}`,
    drop: "Drop",
    dropLabel: (title) => `Drop ${title}`,
    // The buttons that open the forms, each with a + before it.
    habitButton: "Habit",
    questButton: "Quest",
    questlineButton: "Questline",
    newQuest: "New quest",
    addQuest: "Add quest",
    questErrors: {
      400: "At most 30 quests can be open at once.",
    },
    // Quests put off for some other day: dragged onto the moon, seen again only when the small
    // moon by the page's title is pressed.
    dormant: "Dormant",
    dormantToggle: "Dormant quests",
    dormantHint: "Quests for some other day. Wake one, or drag it to your quests.",
    fellAsleep: (title) => `"${title}" is dormant. The moon at the top of the page brings it back.`,
    wake: "Wake",
    wakeLabel: (title) => `Wake ${title}`,
    wokeUp: (title) => `"${title}" is back on your quests.`,
    newQuestline: "New questline",
    startQuestline: "Start a questline",
    addQuestline: "Add questline",
    emptyQuestline: "Nothing in it yet. Drag a quest or a habit here.",
    // A habit in a questline lasts as long as the questline does.
    timesDone: (n) => (n === 0 ? "Not done yet" : n === 1 ? "Done once" : `Done ${n} times`),
    habitOff: "Switched off",
    takeOut: "Take out",
    takeOutLabel: (title) => `Take ${title} out of the questline`,
    habitJoined: "In the questline. The habit switches off when the questline ends.",
    habitTakenOut: "Out of the questline. The habit goes on as before.",
    withHabitsEnded: (paid, titles) => `${paid.replace(/\.$/, "")}. Switched off with it: ${titles.join(", ")}.`,
    moveHabitErrors: {
      400: "At most 10 habits can be on at once.",
      409: "That questline is over.",
    },
    finishQuestline: "Finish",
    finishLabel: (title) => `Finish ${title}`,
    finishedSameDay: "Finished. A questline started today pays no Aura.",
    questlineDeadline: "Deadline",
    daysLeft: (n) => (n === 0 ? "Due today" : n === 1 ? "1 day left" : `${n} days left`),
    fold: "Fold",
    unfold: "Unfold",
    foldLabel: (title) => `Fold ${title}`,
    unfoldLabel: (title) => `Unfold ${title}`,
    openQuests: (n) => (n === 0 ? "No open quests" : n === 1 ? "1 open quest" : `${n} open quests`),
    madeIt: (day) => `Did you make it by ${day}?`,
    answerBy: (day) => `No answer by ${day} counts as failed.`,
    iMadeIt: "I made it",
    madeItLabel: (title) => `I made it: ${title}`,
    iDidnt: "I didn't",
    didntLabel: (title) => `I didn't make it: ${title}`,
    tickFirst: "Tick its quests first.",
    dropQuestlineLabel: (title) => `Drop questline ${title}`,
    dropQuestlineConfirm: (title, hasHabits) =>
      `Drop "${title}"? Its open quests go back to your quest list, and what it earned stays yours.${
        hasHabits ? " Its habits go on without it." : ""}`,
    questlineErrors: {
      400: "At most 5 questlines can be open at once.",
      409: "That questline has changed. Here it is as it is now.",
    },
    // A drop that couldn't be saved: only waking a dormant quest can run into the limit.
    moveErrors: {
      400: "At most 30 quests can be open at once. This one stays dormant.",
      409: "That quest or its questline has changed. Here it is as it is now.",
    },
    wager: "Wager",
    raid: "Boss of the week",
    vice: "Vice",
    hp: (left, max) => `${left} / ${max} HP`,
    raidStatus: { ESCAPED: "Escaped" },
    // A beaten boss, on display until the next one comes on Monday.
    defeated: (bossName) => `${bossName}, defeated`,
    hits: "Recent hits",
    noHits: "No hits yet.",
    hitDamage: (n) => `${n} damage`,
    killingBlow: "killing blow",
    useSkill: (name) => `Use ${name}`,
    skillToCharge: "Charge it in the Monastery",
    skillCharged: "Charged",
    // Today's practice is done and its charge spent: practising again today charges nothing.
    skillTomorrow: "Charges again tomorrow",
    // What a skill did, after its name: "20 damage", or "+20 Aura · 20 damage · killing blow".
    skillUsed: (name, reward) => `${name}: ${reward}`,
    shouted: (name, percent, hours) => `${name}! Your guild hits ${percent}% harder for ${hours} hours.`,
    morale: ({ percent, members, charisma }) => `Morale +${percent}%: ${members} fought yesterday with ${charisma} CHA`,
    inspired: (name, percent, until) => `Inspired by ${name}: every hit +${percent}% until ${until}`,
    skillErrors: { 409: "Not now: the skill needs a charge from the Monastery and a boss to fight." },
    noGuild: "Bosses are fought by a guild.",
    findGuild: "Create or join one in the Aura Farm",
    allHabits: "All habits",
    noHabits: "No habits yet.",
    activeLabel: (title) => `${title} is on`,
    newHabit: "New habit",
    addHabit: "Add habit",
    habitAddedForLater: "Added. It will show here on its days.",
    add: "Add",
    edit: "Edit",
    editLabel: (title) => `Edit ${title}`,
    deleteHabit: "Delete",
    deleteHabitLabel: (title) => `Delete ${title}`,
    deleteHabitConfirm: (title) => `Delete "${title}"? What it already earned stays yours.`,
    save: "Save",
    cancel: "Cancel",
    habitErrors: {
      400: "At most 10 habits can be on at once.",
      409: "You already have a habit with that name.",
    },
    habitEditErrors: {
      409: "You already have a habit with that name.",
    },
  },
  // A quest with gold staked on it, for the first guildmate to finish.
  wagers: {
    none: "No wagers right now.",
    // Read out for the dot on the folded panel.
    fresh: "Something new",
    stake: (n) => `${n} gold`,
    // What the winner gets on top of the stake and the quest's own pay.
    aura: (n) => `${n} Aura`,
    by: (name) => `by ${name}`,
    yours: "Yours",
    won: (name) => `${name} finished it first and took the gold.`,
    wonByMe: "You finished it first and took the gold.",
    lapsed: "Nobody took it.",
    lapsedMine: "Nobody took it. Half the gold and the quest are back with you.",
    ask: "Make it a wager?",
    terms: (days, aura) => `The first guildmate to finish it takes your stake, what the quest pays and ${aura} Aura. `
      + `If nobody does in ${days} days, half the stake and the quest come back to you.`,
    cost: (stake, gold) => `It costs ${stake} of your ${gold} gold.`,
    tooPoor: (stake, gold) => `It costs ${stake} gold. You have ${gold}.`,
    place: (stake) => `Wager ${stake} gold`,
    close: "Close",
    placed: "Wagered. Your guild finds it in the Aura Farm.",
    finishErrors: {
      404: "That wager is not in your guild any more.",
      409: "Too late: that wager is closed.",
    },
  },
  auraFarm: {
    title: "Aura Farm",
    wagers: "Wagers",
    wagerHint: "In the Dungeon, drag a quest onto the coin to wager on it. The first guildmate to finish it takes the gold.",
    avatar: "Your character",
    avatarDescription: (className, aura) => `${className} with ${aura} Aura`,
    equipped: "Equipped",
    nothingEquipped: "Nothing equipped. The Agora sells gear.",
    // Before the first pick the picker is open and the avatar waits; after it, the picker folds away.
    chooseSilhouette: "Choose your silhouette",
    changeSilhouette: "Change silhouette",
    // Another class, behind a fold under the gear; asked once more before it happens.
    changeClass: "Change class",
    changeClassNote: "Your Aura, gold, gear, levels, habits and guild stay. Your class skill and main stat become the new class's, and you pick a new silhouette.",
    changeClassConfirm: (name) =>
      `Become a ${name}? You keep your Aura, gold, gear, levels, habits and guild, and pick a new silhouette.`,
    classChanged: (name) => `You are a ${name} now. Pick your silhouette.`,
    // Each class's five silhouettes, in order; the n-th is /img/silhouettes/<class>-<n>.svg.
    poses: {
      FIGHTER: ["Blade lowered", "Fists up", "Blade on the shoulders", "Foot on a rock", "Crouched lunge"],
      SORCERER: ["Spell in hand", "High collar", "Tall staff", "Arm flung out", "Crooked staff"],
      BARD: ["Hand raised", "Dancing", "Lute", "Seated, thinking", "Arms wide"],
    },
    stats: "Stats",
    level: (n) => `Lv ${n}`,
    xp: (into, next) => `${into} / ${next} XP`,
    flex: "Flex",
    flexLabel: "What achievement do you want to share?",
    flexButton: "Flex",
    flexCount: (n, max) => `${n} / ${max}`,
    flexed: "Flexed.",
    feed: "Feed",
    noFlexes: "No flexes yet. Be the first.",
    you: "you",
    kudos: (n) => `Kudos ${n}`,
    kudosLabel: (name) => `Give kudos to ${name}`,
    kudosGiven: (n) => `Kudos given · ${n}`,
    flexAura: (n) => `+${n} Aura`,
  },
  guild: {
    title: "Guild",
    none: "You are not in a guild.",
    createTitle: "Create a guild",
    name: "Guild name",
    create: "Create",
    joinTitle: "Join with an invite code",
    code: "Invite code",
    join: "Join",
    inviteCode: "Invite code",
    copyCode: "Copy",
    copied: "Copied.",
    copyFailed: "Could not copy. The code is selected, so copy it by hand.",
    members: (n) => `${n} member${n === 1 ? "" : "s"}`,
    // Under the avatars: how to get someone in, and the way out.
    inviteTitle: "Invite",
    memberAura: (n) => `${n} Aura`,
    leave: "Leave guild",
    leaveConfirm: "Leave the guild? Your hits and aura stay yours.",
    createErrors: {
      409: "You are already in a guild.",
    },
    joinErrors: {
      404: "No guild has that invite code.",
      409: "You are already in a guild.",
    },
  },
  agora: {
    title: "Agora",
    subtitle: "The marketplace of wonders, where gold turns into drip.",
    gold: "Gold",
    closed: (opensOnDay, dayNumber) =>
      `The Agora opens on your day ${opensOnDay}. Today is day ${dayNumber}.`,
    // One item's slot, as in "Weapon: a greatsword ..."
    slot: {
      WEAPON: "Weapon",
      SHIELD: "Shield",
      ARMOUR: "Armour",
      HEAD: "Head",
      CLOTHES: "Clothes",
      GEAR: "Gear",
      EFFECT: "Effect",
    },
    // The groups of the Agora.
    slots: {
      WEAPON: "Weapons",
      SHIELD: "Shields",
      ARMOUR: "Armour",
      HEAD: "Head",
      CLOTHES: "Clothes",
      GEAR: "Gear",
      EFFECT: "Effects",
    },
    // On a group's header, next to its price; counts the items for sale.
    owned: (owned, total) => `owned ${owned} of ${total}`,
    price: (n) => `${n} gold`,
    buy: "Buy",
    buyLabel: (price) => `Buy for ${price} gold`,
    equip: "Equip",
    unequip: "Unequip",
    equippedBadge: "Equipped",
    ownedBadge: "Owned",
    equipped: "Equipped",
    nothingEquipped: "Nothing equipped.",
    bought: "Bought.",
    errors: {
      409: "Not enough gold.",
    },
  },
  // The one place without jokes: quiet and serious.
  monastery: {
    title: "Monastery",
    subtitle: "The peaceful eye of the storm.",
    reflection: "Reflection",
    reflectionIntro: (day) => `You fell on ${day}. Stop here for a while before you go on.`,
    lesson: "What happened, and what do you take from it?",
    reminder: "What is the goal you are trying to reach?",
    submit: "Finish the reflection",
    skip: "Skip the reflection",
    auraBack: (lost, back) => (lost
      ? `The fall took ${lost} Aura. Finishing the reflection returns ${back}, skipping it returns none.`
      : "You had no Aura to lose, so there is none to return."),
    reflected: "The reflection is written.",
    skipped: "Skipped.",
    breathing: "Breathing",
    breathingIntro: "One minute. Breathe with the circle.",
    breatheIn: "Breathe in",
    breatheOut: "Breathe out",
    ready: "Ready",
    begin: "Begin",
    stop: "Stop",
    wall: "Stare into a wall",
    wallIntro: "Three minutes. Find an actual wall and stare into it. "
      + "Let yourself be bored - that is where new ideas come from.",
    practiceFirst: (aura) => `The first practice of the day brings +${aura} Aura and charges your class skill.`,
    practiceDone: "Today's practice is already counted. You may still practise.",
    finished: "Finished.",
    past: "Past reflections",
    noPast: "No reflections yet.",
    fallOf: (day) => `The fall of ${day}`,
    errors: {
      409: "This fall can no longer be reflected on.",
    },
  },
  // A break: the player turns to stone and nothing counts until they wake.
  petrification: {
    chamber: "Petrification chamber",
    door: "For the days you have to be away.",
    lore: [
      "An old monk welcomes you into a dark chamber, filled with various statues holding burning candles.",
      "\"See that head on the altar? That is Medusa, one of the monsters of the old era slain by the first adventurers. There is still a field of statues not far from the city, the victims of her rampage. Still not a crack on any of them, like they're frozen in time.",
      "Her spell didn't end with her death, but our ancestors found a way to harness it. Here, pick a candle of any length, light it and stare into her eyes with a prayer in your mind. You'll become petrified, but it will be dispelled once the flame reaches your fingers.\"",
    ],
    effects: "When you're petrified, you can't fall and your streaks stay as they are. You can't do habits or quests or hit the boss either, but you can still flex and give kudos.",
    reason: "Reason for petrification (your guild can see it)",
    until: "Petrified until (that day included)",
    petrify: "Petrify myself",
    leave: "Leave the chamber",
    stone: (day) => `You are petrified until ${day.replaceAll(" ", "\u00a0")}, that\u00a0day\u00a0included.`,
    wakingCounts: "If you wake up now, today counts like any other day.",
    wake: "Wake up",
    notYet: (day) => `You can turn to stone again from ${day}.`,
    // The server's reason for refusing what a statue tries on a page opened before it was one.
    refused: "You are petrified",
    // On the pages, while it lasts, and once after it.
    line: (day) => `You are petrified until ${day}.`,
    toChamber: "To the chamber",
    awake: "You are awake again. You were petrified for this reason:",
    close: "Close",
    state: "Petrified",
    stateUntil: (day) => `Petrified until ${day}`,
    statue: (description) => `${description}, turned to stone`,
  },
};
