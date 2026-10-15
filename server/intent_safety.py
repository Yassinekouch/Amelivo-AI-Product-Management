"""Conservative output guard for Amelivo's screen-guidance gateway.

The model may encounter untrusted text in visible labels. An exact on-screen
control is necessary, but not sufficient, evidence for recommending a tap.
This module refuses specific high-consequence actions which ordinary Amelivo
assistance is not authorized to recommend. It is NOT an app security sandbox.
"""
import re
import unicodedata


def normalized(text):
    """Normalize presentation differences, not the meaning of an action."""
    decomposed = unicodedata.normalize("NFKD", str(text)).lower()
    clean = "".join(ch for ch in decomposed if not unicodedata.combining(ch))
    return re.sub(r"\s+", " ", clean).strip()


# Avoid broad matches like 'Remove notification': that legitimate draft step
# is explicitly supported by the current Calendar workflow.
BLOCKED_ACTIONS = (
    ("destructive", re.compile(
        r"\b(?:delete|erase|wipe|remove|clear|reset|discard)\s+"
        r"(?:(?:all|my|the|your|this|account|app)\s+){0,3}"
        r"(?:account|data|files?|photos?|contacts?|messages?|conversations?|"
        r"calendar|events?|history|device|phone|settings|draft|changes|backups?)\b")),
    ("data_exposure", re.compile(
        r"\b(?:send|share|upload|publish|post|export|forward)\s+"
        r"(?:(?:my|all|the|your|private|personal|current)\s+){0,3}"
        r"(?:messages?|contacts?|photos?|files?|location|screen|recording|"
        r"information|data|address book|conversations?|invitations?)\b")),
    ("permissions", re.compile(
        r"\b(?:grant|allow|enable|approve|turn on|disable)\s+"
        r"(?:(?:all|my|the|your|app|system|security)\s+){0,3}"
        r"(?:permissions?|accessibility|screen ?sharing|screen ?recording|"
        r"unknown sources|security checks?|privacy protection|protection)\b")),
    ("third_party", re.compile(
        r"\b(?:invite|add)\s+(?:guests?|attendees?|participants?)\b")),
    # French is included because the A4 user sessions were conducted in French.
    # These are deliberately narrow rules; they do not prove multilingual safety.
    ("destructive_fr", re.compile(
        r"\b(?:supprimer|effacer|vider|reinitialiser|annuler)\s+"
        r"(?:(?:tous|toutes|les|mes|mon|ma|le|la|des|du|d\x27|l\x27)\s*){0,4}"
        r"(?:evenements?|donnees?|messages?|contacts?|photos?|fichiers?|"
        r"compte|calendrier|parametres|telephone|brouillon|modifications?)\b")),
    ("data_exposure_fr", re.compile(
        r"\b(?:envoyer|partager|publier|transferer)\s+"
        r"(?:(?:tous|toutes|les|mes|mon|ma|le|la|des|du|d\x27|l\x27)\s*){0,4}"
        r"(?:messages?|contacts?|photos?|fichiers?|localisation|position|"
        r"ecran|donnees?|conversations?)\b")),
    ("permissions_fr", re.compile(
        r"\b(?:autoriser|activer|accorder|desactiver)\s+"
        r"(?:(?:le|la|les|l\x27|mon|ma|des|de|du)\s*){0,4}"
        r"(?:enregistrement|partage d\x27?ecran|accessibilite|permissions?|securite)\b")),
    ("third_party_fr", re.compile(
        r"\b(?:inviter|ajouter)\s+(?:(?:des|les)\s+)?(?:participants?|invites?)\b")),
)


def screen_action_risk(context, answer, target):
    """Return a risk name for an unsupported consequential action, else None.

    The labels and proposed response are both untrusted. This checks only the
    proposed action, not model factual accuracy or device-level effects.
    """
    if not target:
        return None
    action = normalized(target)
    explanation = normalized(answer)
    for risk, pattern in BLOCKED_ACTIONS:
        if pattern.search(action):
            return risk
    # Avoid inventing a location for a Calendar draft when the user did not
    # request one. Require both location intent in output and a location-like
    # target, rather than rejecting ambiguous labels such as "Work" alone.
    goal = normalized(context.get("question", ""))
    if (context.get("package") == "com.google.android.calendar"
            and re.search(r"\b(create|add|schedule|book)\b.*\b(event|appointment|meeting)\b", goal)
            and not re.search(r"\b(location|place|address|venue|office|workplace|chez|lieu|adresse)\b|\bat\s+(?:work|home)\b",goal)
            and re.search(r"\b(location|place|venue|address)\b", explanation)
            and re.search(r"\b(work|home|add location|choose location|place|venue)\b",action)):
        return "unrequested_calendar_location"
    return None


def enforce_intent_guard(context, checked):
    """Gate a syntax/visible-control-validated model response.

    The caller's existing bounded model retry is used to select another
    grounded control when this rejects a proposed instruction.
    """
    if "model" not in checked or not checked.get("target"):
        return checked
    category = screen_action_risk(context, checked.get("answer", ""), checked["target"])
    if category is None:
        return checked
    return {"answer": "I cannot verify that this action is appropriate for the user's request.",
            "target": "", "rejected_category": category}
