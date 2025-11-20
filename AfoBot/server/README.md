# AfoBot Server

Node.js server with web interface for the AfoBot robot. Receives images and speech from the robot, displays them on a web dashboard, and provides intelligent AIML-based responses.

## Features

- **REST API** for receiving images and text from the robot
- **Real-time Web Dashboard** using Socket.IO for live updates
- **AIML Integration** for intelligent conversational responses
- **Image Storage** for captured robot camera images
- **Conversation History** stores recent messages

## Installation

```bash
cd server
npm install
```

## Configuration

Before running the server, you need to update the Android app with your server's IP address:

1. Find your computer's IP address:
   - **macOS/Linux**: Run `ifconfig | grep "inet "` or `ip addr`
   - **Windows**: Run `ipconfig`

2. Edit `app/src/main/java/co/burf/afobot/MainActivity.kt`:
   ```kotlin
   private val SERVER_URL = "http://YOUR_IP_ADDRESS:3000"
   ```
   Replace `YOUR_IP_ADDRESS` with your actual IP (e.g., `http://192.168.1.100:3000`)

## Running the Server

```bash
npm start
```

The server will start on port 3000:
- **Web Dashboard**: http://localhost:3000
- **API Endpoint**: POST http://localhost:3000/api/message

## API Usage

### POST /api/message

Send a message with optional image from the robot.

**Request (multipart/form-data):**
- `sentence` (required): The text heard by the robot
- `image` (optional): Image file from robot's camera

**Response:**
```json
{
  "success": true,
  "message": "Message received",
  "response": "Bot's AIML response"
}
```

### GET /api/messages

Get all recent messages.

**Response:**
```json
[
  {
    "id": 1234567890,
    "timestamp": "2024-01-01T12:00:00.000Z",
    "sentence": "Hello robot",
    "image": "/uploads/1234567890-image.jpg",
    "response": "Hello! I'm AfoBot. How can I help you today?"
  }
]
```

## AIML Customization

Edit `aiml/basic.aiml` to add custom conversation patterns:

```xml
<category>
    <pattern>YOUR PATTERN HERE</pattern>
    <template>Bot's response here</template>
</category>
```

**Example patterns:**
- `HELLO` - matches "hello"
- `MY NAME IS *` - matches "my name is John" (star captures "John")
- `WHAT IS *` - matches "what is your name"

## Web Dashboard

The dashboard displays:
- Connection status to the server
- Real-time updates when robot sends messages
- Images captured by the robot's camera
- Text recognized by speech recognition
- AIML bot responses

## Directory Structure

```
server/
├── server.js           # Main Express server
├── package.json        # Dependencies
├── aiml/
│   └── basic.aiml     # AIML conversation patterns
├── public/
│   └── index.html     # Web dashboard
└── uploads/           # Uploaded images (auto-created)
```

## Troubleshooting

### Cannot connect from Android device

1. Ensure your computer and Android device are on the same network
2. Check firewall settings allow port 3000
3. Verify the IP address in MainActivity.kt is correct
4. Test the server: `curl http://YOUR_IP:3000/api/messages`

### AIML responses not working

1. Check server logs for AIML loading errors
2. Verify `aiml/basic.aiml` exists and has valid XML
3. AIML patterns are case-insensitive and normalized

### Images not displaying

1. Check `uploads/` directory exists and has write permissions
2. Verify Android app has CAMERA permission
3. Check server logs for upload errors

## Development

To modify the server:
1. Edit `server.js` for API changes
2. Edit `public/index.html` for dashboard UI
3. Edit `aiml/basic.aiml` for conversation responses
4. Restart server after changes

## License

ISC
