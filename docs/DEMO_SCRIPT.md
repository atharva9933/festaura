# FestAura viva demo script (about 12 minutes)

Preparation (once, before the viva)

1. `database/schema.sql`, then `database/seed_demo.sql`, then `database/seed_feedback.sql`.
2. `src/main/resources/db.properties` filled in. Optional: `email.properties` if you want real emails.
3. `mvn -q clean package -DskipTests`, then start with `mvn clean javafx:run` (or `run-jar.bat`).
4. Plug in a webcam and upload a clear photo for one account if you want to show the face gate (see the checklist, section 9 and 10).

All demo accounts use the password `Admin@123`.

## 1. The idea (1 min)

"FestAura runs a multi-college fest. Three intelligence layers sit on top of the normal event management:
Vision (faces), Mind (machine learning) and Pulse (live analytics)."

## 2. Multi-college event management (2 min) - `admin@festaura.com`

- Dashboard: colleges, participants, published events, registrations (15 colleges, 200 participants, 40 events).
- Manage Events: lifecycle Draft > Published > Registration Open > Closed > Ongoing > Results > Closed. Advance one status and mention that registered participants are emailed.
- Schedule Builder: try to move an event onto an occupied venue and time. Point at the clash message. Move it to a free slot.

## 3. Mind: machine learning (3 min)

- `participant001@demo.festaura.com`: **Recommended for You** (Weka KNN over the participant's category mix, what similar participants joined and what college mates joined).
  Switch to `participant002...` to show the list changes.
- `eventmanager1@demo.festaura.com` > **Mind Insights** > **Retrain models**:
  - K-Means groups participants into interest clusters (the bubble-chart idea from the blueprint, as a table).
  - J48 decision tree predicts no-shows. Say the accuracy shown (cross-validated, about 75%) and open an event to show "Expected attendance X of Y".
- `sponsor1@demo.festaura.com`: ROI card, built from the same predictions. Be upfront that the social reach number uses an assumed multiplier.

## 4. Pulse: live analytics (2 min) - admin

- **Pulse Analytics**: counts, registration trend, top colleges, venue x time heatmap. Wait for "Updated" to tick (15 s refresh).
- Log out > **View the college leaderboard** (public, no login). Explain the points: 10 / 6 / 3 for the podium and 1 per event attended.

## 5. Vision: faces and QR (2 min)

- Participant dashboard > **My Photo & ID Card**: upload a photo (a blurry or faceless photo is rejected), generate the ID card PDF.
- Volunteer > **Open Face Gate**: webcam match gives a green "entry granted"; an unknown face gives a red alert.
  Mention the signed QR pass as the fallback at the **Entry Gate**.

## 6. Results and certificates (2 min)

- `judge1@demo.festaura.com` > **Enter Results**: score three participants of an Ongoing event, **Declare results**.
- Open the generated certificate PDF from `%USERPROFILE%\.festaura\certificates`, then on the login screen **Verify a certificate** with its ID.

## 7. Wrap-up: the business side (1 min) - admin

- **Revenue**: income vs expenses and the break-even sentence. **Feedback**: ratings, frequent words, summary PDF.

## Likely questions

- *Why KNN / J48 / K-Means?* They are the classic, explainable algorithms in Weka; each answers one question (similar people, will they come, what groups exist).
- *How accurate is the no-show model?* Quote the cross-validated figure shown on the Mind Insights screen; the demo data has a built-in pattern, so say it is a demo dataset.
- *Where is the data?* MySQL, 32 tables, plain JDBC with prepared statements; passwords are bcrypt.
- *What stops two people taking the last seat?* Registration locks the event row inside a transaction. Team joins and result declaration use the same idea.
- *What is not built?* Fest creation wizard, drag-and-drop scheduling, in-app payments, web version.
