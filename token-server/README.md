# Free Agora Token Server (Render / Vercel / Railway)

Deploy this folder without Firebase Blaze billing so both the **Patient App** (`uid: 1001`) and **Doctor Partner App** (`uid: 2002`) automatically receive live RTC tokens for any `hc_room_<bookingId>` channel.

## Option A: Deploy Free on Render
1. Push your repo (including `token-server/`) to GitHub.
2. On [render.com](https://render.com), create a **New Web Service** from your repo with Root Directory = `token-server`, Build Command = `npm install`, Start Command = `npm start` (Free plan).
3. Add Environment Variables:
   - `AGORA_APP_ID` = your Agora project App ID (`W9OZtVNEq`)
   - `AGORA_APP_CERTIFICATE` = your Agora project Primary Certificate
4. Copy the Render URL (e.g. `https://your-service.onrender.com`) and set it as `AGORA_TOKEN_SERVER_URL` in AI Studio **Secrets panel** (or inside the Video Setup modal in the app).

## Option B: Deploy Free on Vercel
1. Install Vercel CLI or import the `token-server` folder on [vercel.com](https://vercel.com).
2. Add `AGORA_APP_ID` and `AGORA_APP_CERTIFICATE` in Project Environment Variables and deploy.
3. Copy your Vercel URL and set it as `AGORA_TOKEN_SERVER_URL`.

## Endpoint Contract
`POST /rtcToken`
```json
{
  "channelName": "hc_room_booking123",
  "uid": 1001,
  "role": "patient",
  "bookingId": "booking123"
}
```
Response `200 OK`:
```json
{
  "token": "007...",
  "appId": "...",
  "channelName": "hc_room_booking123",
  "uid": 1001,
  "expiresAt": 1900000000
}
```
