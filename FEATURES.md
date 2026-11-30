# Travel Companion App — Feature Roadmap

Android native (Kotlin + Jetpack Compose) · Google sign-in · Firebase (free Spark plan)

Money splitting is the hook that gets the group in; trip features keep them using it.

---

## Group expense splitting — ✅ shipped in v0.1
- Google sign-in
- Create a trip; join by link or QR code (NFC bump later)
- Live trip feed: every expense visible to everyone as it happens
- Fast manual entry: number pad (voice entry later)
- Face-chip split popup: everyone selected by default, tap to remove
- Balances + live trip total
- Fewest-transfers settle-up with one-tap UPI links (`upi://pay?...`)
- Mark as settled (confirmed by the person who received the money)
- Offline mode (Firestore offline support)

## UPI auto-capture & smarter splitting — ✅ first part shipped in v0.2–v0.3
- ✅ v0.2 Notification listener: reads UPI app notifications and bank debit SMS
  and pops up "₹X to Merchant. Add to trip?" with [Everyone] [Pick people] [Later] (swipe to skip)
- ✅ v0.2 Trip mode: only asks while auto-add is on for a trip
- ✅ v0.3 "Same group as last time" suggestion
- ✅ v0.3 "I'm away" switch
- ✅ v0.3 "Split later" list (kept out of balances until split); nightly reminder still to do
- ✅ v0.9 Uneven splits: equally, by shares (2× for whoever had double) or exact amounts with "Split the rest equally"; "paid for someone" = pick just them
- Split by item; claim your dish from a bill photo (ML Kit OCR, free, on-device)
- Car groups and room groups (fuel/tolls by car, hotel by room)
- Preference-based exclusions (non-drinker, veg), using merchant names
- Join/leave dates for late joiners and early leavers
- Couples count as one share (optional)
- Sub-trips (e.g. "Beach day" group inside the main trip)
- Merchant memory (IRCTC → travel, everyone)
- Time-of-day guess (1 AM bar → "Night-out crew only?")
- Repeat payments (hotel per night)
- Tip and round-off buttons
- Screenshot import (for iPhone users / missed notifications)
- Voice entry ("300 at dhaba for me, Amit and Priya")

## Trust & fair play (no more arguments) — ✅ core shipped in v0.4
- ✅ v0.4 Everyone confirms ("✓ Mine") or rejects ("Not me") their own share; silence = yes after 6 hours
- ✅ v0.4 Anyone can add or remove themselves; edits, deletions, joins/leaves and locking show in the feed as history
- ✅ v0.4 Duplicate catcher: warns before saving the same amount twice within 30 min, flags look-alikes in the feed
- ✅ v0.4 Lock the trip (creator only): expenses frozen, repayments still work, auto-add switches off
- "Get me one too 🙏" requests from friends who aren't there
- Dispute vote (group poll, majority wins)
- Proof attachment (UPI receipt screenshot / bill photo) — needs Firebase Storage, which requires the paid Blaze plan
- Push alerts to other phones ("Rahul added ₹300, your share ₹100") — needs a server (Cloud Functions, Blaze plan); for now everything shows live in the app

## Money tools — ✅ first part shipped in v0.5
- ✅ v0.5 "Who should pay next?": the feed names whoever is furthest behind (among people present)
- ✅ v0.5 Budget meter (per person, orange at 80%, red when over); anyone can set it, the change is logged
- ✅ v0.5 Auto categories (Food, Drinks, Fuel & road, Travel, Stay, Fun, Shopping) from descriptions and payee names, shown as bars in Insights
- ✅ v0.5 Export the whole trip as a spreadsheet (CSV): expenses, repayments, balances
- ✅ (v0.1) Settle with the fewest transfers: debts are already netted, so Amit pays Priya directly
- Pre-trip bookings (train tickets, hotel deposit)
- Shared money pool / kitty
- Advance payments, deducted later
- Cash tracker (ATM withdrawals, cash spends against it)
- Foreign trips: auto currency conversion
- Nudges and owe-meme reminders for people who owe money (needs push notifications → server)
- Export to PDF

## Live map & travel safety — ✅ first part shipped in v0.6
- ✅ v0.6 Live map of the group (OpenStreetMap, free, no API key); sharing is opt-in per person and shows an ongoing "Sharing your location" notification with Stop
- ✅ v0.6 Convoy alert: anyone 2 km+ from the rest of the group triggers an alert on everyone's phone that's sharing
- ✅ v0.6 "Regroup here" pin with your distance to it
- ✅ v0.6 Battery level and "last seen" for each person (red when battery ≤ 15%)
- ✅ v0.6 SOS button: alert on every sharing phone (no push server: the sharing service listens), red pin, banner in the trip
- Optional GPS to mark who's nearby/away in the split popup (a hint, never a rule)
- Arrival alerts ("Neha reached the hotel ✅")
- "Stopped too long" check (biker not moving for 15 min on a highway)
- Crash detection (sudden stop → SOS countdown)
- Check-in timer for solo treks
- Offline breadcrumbs (trail saved without internet)
- Emergency info card (blood group, emergency contact)
- Low-power tracking mode (updates every few minutes)
- SOS alerts to people who aren't sharing their location (needs push notifications → server)

## Group comms & trip planning — ✅ most shipped in v0.7
- ✅ v0.7 Quick signals on the map: ⛽ Fuel stop · 🍛 Food break · ✋ Wait for me · ⚠️ Slow down · ✅ Reached (alerts everyone sharing their location)
- ✅ v0.7 Shared itinerary by day, sorted by time, with rough costs and a per-person estimate
- ✅ v0.7 Group polls (2–6 options, change your vote, creator closes, 🏆 winner)
- ✅ v0.7 Shared packing list: "I'll bring it", tick off when packed, unclaimed items highlighted
- ✅ v0.7 Booking vault (PNRs, confirmation numbers, notes; tap to copy). Text only: file uploads need the paid plan
- Push-to-talk walkie-talkie for the group (needs a voice streaming server)
- Weather and road alerts along the route
- Trip templates (reuse the same group, cars, rooms)

## Social, fun & memories — ✅ core shipped in v0.8
- ✅ v0.8 Expense reactions (😂 🔥 💀 😍 🙏, one per person) and comments
- ✅ v0.8 Nightly recap at 9 PM (opt-in, on this phone), with "Preview now"
- ✅ v0.8 Trip Wrapped: total, who funded the trip, priciest moment, busiest day, top category, chai count, a personality for everyone; share as a story-sized image
- Live leaderboard (most generous, most in debt)
- Challenges ("Keep today under ₹1,000 each") with badges
- Spending map (each expense pinned where it was paid)
- Shared trip album, photos linked to expenses (needs Firebase Storage → paid plan)
- Trip route replay (needs a stored location trail; off by default for privacy)
- Year in review, friend stats ("You and Amit: 6 trips")
- Ongoing groups (flatmates, office lunch)

---

## Things to watch out for
- **Firebase free plan:** avoid Cloud Functions (needs paid Blaze plan); do balance math on the phone
- **Play Store:** one-time $25 developer fee; background location needs strong justification
  (safety/convoy is valid); notification access needs a permission declaration
- **Battery:** live tracking drains phones; offer low-power mode
- **Privacy:** location sharing opt-in per person, auto-off when the trip ends
- **iPhone:** no notification access; manual, voice or screenshot entry only
- **Scope:** ship one milestone at a time (tagged v0.1, v0.2, …) and test each on a real trip

## Name ideas
Tripsy · Squad · Yatra · GoGang · Caravan
