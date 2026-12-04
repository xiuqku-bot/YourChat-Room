const express = require("express");
const { AccessToken } = require("livekit-server-sdk");
const app = express();

const { LIVEKIT_URL, LIVEKIT_API_KEY, LIVEKIT_API_SECRET, PORT = 3000 } = process.env;
if (!LIVEKIT_URL || !LIVEKIT_API_KEY || !LIVEKIT_API_SECRET) {
  throw new Error("Set LIVEKIT_URL, LIVEKIT_API_KEY, and LIVEKIT_API_SECRET");
}

// IMPORTANT: Protect this endpoint with Firebase ID-token verification before production.
app.get("/token", async (req, res) => {
  const room = String(req.query.room || "");
  const identity = String(req.query.identity || "");
  if (!room || !identity || room.length > 128 || identity.length > 128) {
    return res.status(400).json({ error: "room and identity are required" });
  }
  const token = new AccessToken(LIVEKIT_API_KEY, LIVEKIT_API_SECRET, {
    identity,
    ttl: "1h",
  });
  token.addGrant({ roomJoin: true, room, canPublish: true, canSubscribe: true });
  res.json({ url: LIVEKIT_URL, token: await token.toJwt() });
});
app.listen(PORT, () => console.log(`YourChat token service listening on ${PORT}`));
