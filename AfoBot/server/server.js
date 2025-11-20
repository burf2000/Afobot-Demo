const express = require('express');
const multer = require('multer');
const http = require('http');
const socketIO = require('socket.io');
const cors = require('cors');
const path = require('path');
const fs = require('fs');
const AIMLInterpreter = require('aiml-high');

const app = express();
const server = http.createServer(app);
const io = socketIO(server);

const PORT = process.env.PORT || 3000;

// Middleware
app.use(cors());
app.use(express.json());
app.use(express.static('public'));

// Create uploads directory if it doesn't exist
const uploadsDir = path.join(__dirname, 'uploads');
if (!fs.existsSync(uploadsDir)) {
  fs.mkdirSync(uploadsDir);
}

// Configure multer for file uploads
const storage = multer.diskStorage({
  destination: (req, file, cb) => {
    cb(null, uploadsDir);
  },
  filename: (req, file, cb) => {
    const timestamp = Date.now();
    cb(null, `${timestamp}-${file.originalname}`);
  }
});

const upload = multer({
  storage: storage,
  limits: { fileSize: 10 * 1024 * 1024 } // 10MB limit
});

// Initialize AIML interpreter
let aimlInterpreter = null;
try {
  aimlInterpreter = new AIMLInterpreter({ name: 'AfoBot' });
  const aimlPath = path.join(__dirname, 'aiml', 'basic.aiml');
  if (fs.existsSync(aimlPath)) {
    const aimlContent = fs.readFileSync(aimlPath, 'utf8');
    // Try to load AIML - the API varies by version
    if (typeof aimlInterpreter.loadAIMLFromString === 'function') {
      aimlInterpreter.loadAIMLFromString(aimlContent);
    } else if (typeof aimlInterpreter.loadAIML === 'function') {
      aimlInterpreter.loadAIML(aimlContent);
    }
    console.log('AIML interpreter initialized');
  }
} catch (error) {
  console.warn('AIML initialization failed, using fallback responses:', error.message);
  aimlInterpreter = null;
}

// Simple fallback response generator
function getSimpleResponse(text) {
  const lower = text.toLowerCase();

  if (lower.includes('hello') || lower.includes('hi ')) {
    return "Hello! I'm AfoBot. How can I help you?";
  } else if (lower.includes('how are you')) {
    return "I'm doing great! Thanks for asking.";
  } else if (lower.includes('thank')) {
    return "You're welcome!";
  } else if (lower.includes('bye') || lower.includes('goodbye')) {
    return "Goodbye! Have a great day!";
  } else if (lower.includes('name')) {
    return "My name is AfoBot!";
  } else if (lower.includes('who are you')) {
    return "I'm AfoBot, a friendly robot assistant!";
  } else {
    return `I heard you say: "${text}". That's interesting!`;
  }
}

// Store recent messages
const messages = [];
const MAX_MESSAGES = 50;

// Socket.IO connection
io.on('connection', (socket) => {
  console.log('Client connected:', socket.id);

  // Send recent messages to newly connected clients
  socket.emit('initial-messages', messages);

  socket.on('disconnect', () => {
    console.log('Client disconnected:', socket.id);
  });
});

// API endpoint to receive sentence and image from robot
app.post('/api/message', upload.single('image'), async (req, res) => {
  try {
    const { sentence } = req.body;
    const imagePath = req.file ? `/uploads/${req.file.filename}` : null;

    if (!sentence) {
      return res.status(400).json({ error: 'Sentence is required' });
    }

    console.log('Received message:', sentence);
    console.log('Image:', imagePath);

    // Get bot response using simple pattern matching
    const botResponse = getSimpleResponse(sentence);
    console.log('Bot Response:', botResponse);

    // Create message object
    const message = {
      id: Date.now(),
      timestamp: new Date().toISOString(),
      sentence: sentence,
      image: imagePath,
      response: botResponse
    };

    // Add to messages array (keep only last MAX_MESSAGES)
    messages.push(message);
    if (messages.length > MAX_MESSAGES) {
      messages.shift();
    }

    // Broadcast to all connected clients
    io.emit('new-message', message);

    // Send response back to robot
    res.json({
      success: true,
      message: 'Message received',
      response: botResponse
    });

  } catch (error) {
    console.error('Error processing message:', error);
    res.status(500).json({ error: 'Internal server error' });
  }
});

// Get all messages
app.get('/api/messages', (req, res) => {
  res.json(messages);
});

// Serve uploaded images
app.use('/uploads', express.static(uploadsDir));

// Start server
server.listen(PORT, () => {
  console.log(`Server running on http://localhost:${PORT}`);
  console.log(`Web interface: http://localhost:${PORT}`);
  console.log(`API endpoint: POST http://localhost:${PORT}/api/message`);
});
