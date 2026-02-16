document.addEventListener('DOMContentLoaded', () => {

    // ===== DOM Elements =====
    const dropZone = document.getElementById('dropZone');
    const fileInput = document.getElementById('fileInput');
    const uploadSection = document.getElementById('uploadSection');
    const convertSection = document.getElementById('convertSection');
    const loadingSection = document.getElementById('loadingSection');
    const resultSection = document.getElementById('resultSection');
    const errorSection = document.getElementById('errorSection');

    const fileName = document.getElementById('fileName');
    const fileSize = document.getElementById('fileSize');
    const removeFileBtn = document.getElementById('removeFileBtn');
    const targetFormat = document.getElementById('targetFormat');
    const convertBtn = document.getElementById('convertBtn');
    const downloadBtn = document.getElementById('downloadBtn');
    const newConvertBtn = document.getElementById('newConvertBtn');
    const retryBtn = document.getElementById('retryBtn');
    const resultInfo = document.getElementById('resultInfo');
    const errorMessage = document.getElementById('errorMessage');

    // ===== State =====
    let selectedFile = null;
    let convertedBlob = null;
    let convertedFileName = '';

    // ===== Drop Zone Events =====
    dropZone.addEventListener('click', () => fileInput.click());

    dropZone.addEventListener('dragover', (e) => {
        e.preventDefault();
        dropZone.classList.add('drag-over');
    });

    dropZone.addEventListener('dragleave', () => {
        dropZone.classList.remove('drag-over');
    });

    dropZone.addEventListener('drop', (e) => {
        e.preventDefault();
        dropZone.classList.remove('drag-over');
        if (e.dataTransfer.files.length > 0) {
            handleFileSelect(e.dataTransfer.files[0]);
        }
    });

    fileInput.addEventListener('change', () => {
        if (fileInput.files.length > 0) {
            handleFileSelect(fileInput.files[0]);
        }
    });

    // ===== Button Events =====
    removeFileBtn.addEventListener('click', resetToUpload);

    convertBtn.addEventListener('click', startConversion);

    downloadBtn.addEventListener('click', () => {
        if (convertedBlob) {
            triggerDownload(convertedBlob, convertedFileName);
        }
    });

    newConvertBtn.addEventListener('click', resetToUpload);

    retryBtn.addEventListener('click', resetToUpload);

    // ===== File Handling =====
    function handleFileSelect(file) {
        selectedFile = file;
        fileName.textContent = file.name;
        fileSize.textContent = formatFileSize(file.size);

        showSection('convert');
        loadTargetFormats(file.name);
    }

    function getExtension(name) {
        const dotIndex = name.lastIndexOf('.');
        return dotIndex >= 0 ? name.substring(dotIndex + 1).toLowerCase() : '';
    }

    function formatFileSize(bytes) {
        if (bytes < 1024) return bytes + ' B';
        if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB';
        return (bytes / (1024 * 1024)).toFixed(1) + ' MB';
    }

    // ===== API: Load Target Formats =====
    async function loadTargetFormats(name) {
        const ext = getExtension(name);
        if (!ext) {
            showError('Cannot detect file extension.');
            return;
        }

        targetFormat.disabled = true;
        targetFormat.innerHTML = '<option value="">Loading...</option>';
        convertBtn.disabled = true;

        try {
            const response = await fetch('/api/formats/' + encodeURIComponent(ext) + '/targets');

            if (!response.ok) {
                const err = await response.json().catch(() => null);
                throw new Error(err?.message || 'Unsupported file format: ' + ext);
            }

            const formats = await response.json();

            if (formats.length === 0) {
                targetFormat.innerHTML = '<option value="">No available formats</option>';
                return;
            }

            targetFormat.innerHTML = '<option value="">-- Select format --</option>';
            formats.forEach((f) => {
                const option = document.createElement('option');
                option.value = f.extension;
                option.textContent = f.extension.toUpperCase() + ' (' + f.mimeType + ')';
                targetFormat.appendChild(option);
            });

            targetFormat.disabled = false;

            targetFormat.addEventListener('change', () => {
                convertBtn.disabled = !targetFormat.value;
            });

        } catch (err) {
            showError(err.message);
        }
    }

    // ===== API: Convert File =====
    async function startConversion() {
        if (!selectedFile || !targetFormat.value) return;

        const targetExt = targetFormat.value;
        showSection('loading');

        try {
            const formData = new FormData();
            formData.append('file', selectedFile);
            formData.append('targetFormat', targetExt);

            const response = await fetch('/api/convert', {
                method: 'POST',
                body: formData,
            });

            if (!response.ok) {
                const err = await response.json().catch(() => null);
                throw new Error(err?.message || 'Conversion failed (HTTP ' + response.status + ')');
            }

            convertedBlob = await response.blob();

            // Build output filename from Content-Disposition or fallback
            const disposition = response.headers.get('Content-Disposition');
            if (disposition && disposition.includes('filename=')) {
                const match = disposition.match(/filename="?([^";\n]+)"?/);
                convertedFileName = match ? match[1] : buildOutputName(selectedFile.name, targetExt);
            } else {
                convertedFileName = buildOutputName(selectedFile.name, targetExt);
            }

            resultInfo.textContent = convertedFileName + ' (' + formatFileSize(convertedBlob.size) + ')';
            showSection('result');

            // Auto-download
            triggerDownload(convertedBlob, convertedFileName);

        } catch (err) {
            showError(err.message);
        }
    }

    // ===== Download =====
    function triggerDownload(blob, name) {
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = name;
        document.body.appendChild(a);
        a.click();
        document.body.removeChild(a);
        URL.revokeObjectURL(url);
    }

    function buildOutputName(originalName, targetExt) {
        const dotIndex = originalName.lastIndexOf('.');
        const baseName = dotIndex >= 0 ? originalName.substring(0, dotIndex) : originalName;
        return baseName + '.' + targetExt;
    }

    // ===== UI State Management =====
    function showSection(section) {
        uploadSection.classList.add('hidden');
        convertSection.classList.add('hidden');
        loadingSection.classList.add('hidden');
        resultSection.classList.add('hidden');
        errorSection.classList.add('hidden');

        switch (section) {
            case 'upload':
                uploadSection.classList.remove('hidden');
                break;
            case 'convert':
                convertSection.classList.remove('hidden');
                break;
            case 'loading':
                loadingSection.classList.remove('hidden');
                break;
            case 'result':
                resultSection.classList.remove('hidden');
                break;
            case 'error':
                errorSection.classList.remove('hidden');
                break;
        }
    }

    function showError(message) {
        errorMessage.textContent = message;
        showSection('error');
    }

    function resetToUpload() {
        selectedFile = null;
        convertedBlob = null;
        convertedFileName = '';
        fileInput.value = '';
        targetFormat.innerHTML = '<option value="">-- Select format --</option>';
        targetFormat.disabled = true;
        convertBtn.disabled = true;
        showSection('upload');
    }
});
