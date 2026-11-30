# Coders

## AI-use disclosure

OpenAI, Codex, "Implement US 01.04.03: add pending lottery offers, entrant accept and decline
actions, and their unit and instrumented tests", 2026-11-06, was used to assist with the Pending
reservation status, lottery-offer persistence helper, entrant reservation screen, and related
tests. 

OpenAI, Codex, "Implement US 01.08.02: add, update, and remove profile images stored as
Firestore data URLs", 2026-11-22, was used to assist with profile-image persistence, bounded
image encoding, profile controls, and related tests.

OpenAI, Codex, "Implement US 02.01.01: register campsites with required details, an optional
encoded image, and tags", 2026-11-25, was used to assist with registration validation, atomic
campsite and image persistence, registration controls, and related tests.

OpenAI, Codex, "Add campsite image uploads to owner listings", 2026-11-26, was used to assist
with deterministic campsite-image persistence, owner-list image controls, and related tests.

OpenAI, Codex, "Enable image selection while creating a campsite", 2026-11-26, was used to assist
with connecting the creation-form image picker to campsite-image persistence.

OpenAI, Codex, "Implement US 01.01.06: allow an entrant to join an active lottery from campsite
details", 2026-11-27, was used to assist with active-lottery validation, the campsite-details
joining controls, and related unit and instrumented tests.

Anthropic, Claude Code, "Implement US 01.02.01: allow an entrant to join the waiting list for an
active campsite lottery", 2026-11-27, was used to assist with the shared waiting-list join rule,
duplicate-join and lottery-manager handling on the campsite details screen, the entrant Waitlists
screen in My Stuff, and related unit and instrumented tests.

Anthropic, Claude Code, "Implement US 01.02.02: allow an entrant to leave a campsite lottery
waiting list", 2026-11-28, was used to assist with the shared waiting-list leave rule, the Leave
Lottery control and confirmation on the Waitlists screen, and related unit and instrumented tests.

Anthropic, Claude Code, "Implement US 02.11.01: require entrants to acknowledge campsite rules and
policies before confirming a reservation", 2026-11-28, was used to assist with the shared
reservation-confirmation rule, rules extraction from campsite descriptions, the rules checkbox and
Confirm Reservation gating on the entrant reservations screen, the owner-facing acknowledgement
label, and related unit and instrumented tests.

Anthropic, Claude Code, "Implement US 01.04.01: show lottery winners the available dates for the
campsite they won", 2026-11-28, was used to assist with the available-date rules for a lottery's
availability window and reservations, the winner-only available dates calendar, its entry points
from Waitlists and My Bookings, and related unit and instrumented tests.

Anthropic, Claude Code, "Implement US 01.04.02: let a multi-campsite lottery winner choose a
campsite and dates", 2026-11-28, was used to assist with the shared booking-selection rule and
booking period check, the date-range selection model, saving a winner's pending lottery booking,
the campsite list, date selection, and Confirm controls on the available dates screen, and related
unit and instrumented tests.

Anthropic, Claude Code, "Show campsite images on the entrant search screen, left of the campsite
details with the QR code on the right", 2026-11-29, was used to assist with the read-only campsite
image thumbnail on entrant search results, its live Firestore image listener and placeholder, and
the related instrumented test.
