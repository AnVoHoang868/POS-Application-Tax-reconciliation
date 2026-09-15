import os
import uvicorn
from app.server import app

if __name__ == "__main__":
    port = int(os.getenv("PORT", "8002"))
    uvicorn.run("app.server:app", host="0.0.0.0", port=port, reload=True)
