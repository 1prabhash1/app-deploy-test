from flask import Flask, request, render_template_string
from pathlib import Path
import zipfile
import tempfile
import shutil
import os

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 500 * 1024 * 1024

ROOT = Path(
    os.popen("git rev-parse --show-toplevel").read().strip()
).resolve()

HTML = """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>GitHub ZIP Upload</title>
<style>
body {
 background:#101827;
 color:white;
 font-family:Arial;
 text-align:center;
 padding:30px 12px;
}
main {
 background:#24334b;
 padding:25px;
 border-radius:16px;
 max-width:450px;
 margin:auto;
}
input,button {
 padding:13px;
 margin:12px 0;
 width:90%;
 border-radius:8px;
}
button {
 background:#2878ff;
 color:white;
 border:0;
 font-size:17px;
}
</style>
</head>
<body>
<main>
<h1>🚀 GitHub ZIP Upload</h1>
<p>Upload your Android project ZIP</p>
<form method="POST" enctype="multipart/form-data">
<input type="file" name="zip" accept=".zip" required>
<button type="submit">Upload & Extract</button>
</form>
<p>{{message}}</p>
</main>
</body>
</html>
"""

@app.route("/", methods=["GET", "POST"])
def upload():
    message = "Waiting for ZIP upload..."

    if request.method == "POST":
        f = request.files.get("zip")

        if not f or not f.filename.lower().endswith(".zip"):
            return render_template_string(
                HTML, message="Please select a ZIP file."
            )

        try:
            with tempfile.TemporaryDirectory() as temp:
                archive = Path(temp) / "upload.zip"
                staging = Path(temp) / "extracted"
                staging.mkdir()

                f.save(archive)

                with zipfile.ZipFile(archive) as z:
                    entries = z.infolist()

                    if len(entries) > 10000:
                        raise ValueError("Too many files")

                    total = sum(x.file_size for x in entries)
                    if total > 1024**3:
                        raise ValueError("Extracted size exceeds 1 GB")

                    for item in entries:
                        target = (staging / item.filename).resolve()
                        if not target.is_relative_to(staging.resolve()):
                            raise ValueError("Unsafe ZIP path")

                    z.extractall(staging)

                children = list(staging.iterdir())
                source = staging

                if len(children) == 1 and children[0].is_dir():
                    source = children[0]

                for item in source.iterdir():
                    if item.name == ".git":
                        continue

                    dest = ROOT / item.name

                    if item.is_dir():
                        if dest.exists():
                            shutil.rmtree(dest)
                        shutil.copytree(item, dest)
                    else:
                        shutil.copy2(item, dest)

            message = "SUCCESS! Project extracted into GitHub repository."

        except Exception as e:
            message = "ERROR: " + str(e)

    return render_template_string(HTML, message=message)


@app.errorhandler(413)
def too_large(e):
    return "ZIP exceeds 500 MB upload limit.", 413


if __name__ == "__main__":
    print("Repository:", ROOT)
    print("Upload server: http://localhost:8001")
    app.run(host="0.0.0.0", port=8001)
