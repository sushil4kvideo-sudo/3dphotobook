import * as THREE from './vendor/three.module.min.js';

/**
 * Three.js Interactive 3D Wooden Bookshelf Engine
 * Renders real 3D hardcover photo albums standing on walnut gallery shelves
 * with real-time cast shadows, cover textures, page-block depth, 3D tilt, and scroll.
 */

const container = document.getElementById('shelf-canvas-container');

const scene = new THREE.Scene();

const camera = new THREE.PerspectiveCamera(
  38,
  window.innerWidth / Math.max(window.innerHeight, 1),
  0.1,
  60
);

const renderer = new THREE.WebGLRenderer({
  antialias: true,
  alpha: true,
  powerPreference: 'high-performance',
});
renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
renderer.setSize(window.innerWidth, window.innerHeight);
renderer.shadowMap.enabled = true;
renderer.shadowMap.type = THREE.PCFSoftShadowMap;
renderer.toneMapping = THREE.ACESFilmicToneMapping;
renderer.toneMappingExposure = 1.08;
renderer.outputColorSpace = THREE.SRGBColorSpace;
container.appendChild(renderer.domElement);

// Warm gallery lighting
const ambientLight = new THREE.AmbientLight(0xfff6ed, 0.95);
scene.add(ambientLight);

const hemiLight = new THREE.HemisphereLight(0xfffaf3, 0x8d6c52, 0.72);
scene.add(hemiLight);

const keyLight = new THREE.DirectionalLight(0xfff1de, 2.2);
keyLight.position.set(2.4, 5.2, 4.8);
keyLight.castShadow = true;
keyLight.shadow.mapSize.width = 2048;
keyLight.shadow.mapSize.height = 2048;
keyLight.shadow.camera.near = 1.0;
keyLight.shadow.camera.far = 16.0;
keyLight.shadow.camera.left = -3.4;
keyLight.shadow.camera.right = 3.4;
keyLight.shadow.camera.top = 5.0;
keyLight.shadow.camera.bottom = -5.0;
keyLight.shadow.bias = -0.0004;
keyLight.shadow.normalBias = 0.014;
scene.add(keyLight);

const rimLight = new THREE.DirectionalLight(0xeef4ff, 0.55);
rimLight.position.set(-3.2, 2.2, 2.4);
scene.add(rimLight);

// Procedural walnut wood texture for shelves & uprights
function createWalnutTexture() {
  const c = document.createElement('canvas');
  c.width = 512;
  c.height = 512;
  const ctx = c.getContext('2d');
  const grad = ctx.createLinearGradient(0, 0, 512, 0);
  grad.addColorStop(0, '#8d5d3b');
  grad.addColorStop(0.5, '#73482b');
  grad.addColorStop(1, '#996743');
  ctx.fillStyle = grad;
  ctx.fillRect(0, 0, 512, 512);

  for (let i = 0; i < 160; i++) {
    const y = (i / 160) * 512;
    ctx.strokeStyle = i % 4 === 0 ? 'rgba(42,22,10,0.22)' : 'rgba(240,192,144,0.10)';
    ctx.lineWidth = i % 6 === 0 ? 2.4 : 1.0;
    ctx.beginPath();
    ctx.moveTo(0, y);
    ctx.bezierCurveTo(150, y - 5 + Math.sin(i) * 5, 360, y + 4, 512, y - 2);
    ctx.stroke();
  }
  const tex = new THREE.CanvasTexture(c);
  tex.wrapS = THREE.RepeatWrapping;
  tex.wrapT = THREE.RepeatWrapping;
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

// Procedural ivory paper edge texture
function createPageEdgeTexture() {
  const c = document.createElement('canvas');
  c.width = 128;
  c.height = 256;
  const ctx = c.getContext('2d');
  ctx.fillStyle = '#f4eee2';
  ctx.fillRect(0, 0, 128, 256);
  for (let x = 0; x < 128; x += 4) {
    ctx.fillStyle = x % 8 === 0 ? 'rgba(95,75,55,0.16)' : 'rgba(255,255,255,0.22)';
    ctx.fillRect(x, 0, 1.5, 256);
  }
  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

const walnutTex = createWalnutTexture();
const pageEdgeTex = createPageEdgeTexture();

const shelfWoodMat = new THREE.MeshStandardMaterial({
  map: walnutTex,
  roughness: 0.62,
  metalness: 0.04,
});

const sideFrameMat = new THREE.MeshStandardMaterial({
  map: walnutTex,
  color: 0xb88b68,
  roughness: 0.68,
  metalness: 0.04,
});

const bracketMat = new THREE.MeshStandardMaterial({
  color: 0x3b2618,
  roughness: 0.45,
  metalness: 0.35,
});

const backWallMat = new THREE.MeshStandardMaterial({
  color: 0xe6dac9,
  roughness: 0.94,
  metalness: 0.0,
});

const paperBlockMat = new THREE.MeshStandardMaterial({
  map: pageEdgeTex,
  color: 0xfbf7ef,
  roughness: 0.85,
});

const textureLoader = new THREE.TextureLoader();
textureLoader.setCrossOrigin('anonymous');

function createCoverFallback(title, coverHex) {
  const c = document.createElement('canvas');
  c.width = 384;
  c.height = 480;
  const ctx = c.getContext('2d');
  ctx.fillStyle = coverHex || '#D8CFC2';
  ctx.fillRect(0, 0, c.width, c.height);
  ctx.fillStyle = '#FFFFFF';
  ctx.font = 'bold 34px sans-serif';
  ctx.textAlign = 'center';
  ctx.fillText((title || 'MEMORY').slice(0, 14), c.width / 2, c.height * 0.36);
  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  return tex;
}

function loadCoverTexture(url, title, coverHex) {
  const fallback = createCoverFallback(title, coverHex);
  if (!url) return fallback;
  const maxAniso = Math.min(8, renderer.capabilities.getMaxAnisotropy());
  const tex = textureLoader.load(
    url,
    (loaded) => {
      loaded.colorSpace = THREE.SRGBColorSpace;
      loaded.anisotropy = maxAniso;
      loaded.needsUpdate = true;
    },
    undefined,
    () => {}
  );
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.anisotropy = maxAniso;
  return tex;
}

// Root bookcase group
const bookcaseGroup = new THREE.Group();
scene.add(bookcaseGroup);

const COLS_PER_ROW = 3;
const ROW_SPACING = 1.56;
const BOOK_W = 0.80;
const BOOK_H = 1.06;
const SHELF_WIDTH = 3.22;
const SHELF_DEPTH = 0.72;
const SHELF_THICK = 0.078;

let bookItems = []; // { bookId, group, frontBoardPivot, basePos, baseRotY, selectAnim, isOpening }
let hitMeshes = [];
let shelfRowsCount = 1;
let maxScrollY = 0;

let targetScrollY = 0;
let currentScrollY = 0;
let targetYawDeg = -6;
let currentYawDeg = -6;
let targetPitchDeg = 10;
let currentPitchDeg = 10;

let isDarkTheme = false;

function applyThemeColors(dark) {
  isDarkTheme = Boolean(dark);
  if (isDarkTheme) {
    backWallMat.color.setHex(0x251c17);
    ambientLight.intensity = 0.85;
    hemiLight.groundColor.setHex(0x3b2a20);
  } else {
    backWallMat.color.setHex(0xebe0d2);
    ambientLight.intensity = 0.98;
    hemiLight.groundColor.setHex(0x9a7c63);
  }
}

function clearBookcase() {
  while (bookcaseGroup.children.length > 0) {
    const child = bookcaseGroup.children[0];
    bookcaseGroup.remove(child);
    child.traverse((obj) => {
      if (obj.geometry) obj.geometry.dispose();
      if (obj.material) {
        if (Array.isArray(obj.material)) {
          obj.material.forEach((m) => {
            if (m.map && m.map !== walnutTex && m.map !== pageEdgeTex) m.map.dispose();
            m.dispose();
          });
        } else {
          if (obj.material.map && obj.material.map !== walnutTex && obj.material.map !== pageEdgeTex) {
            obj.material.map.dispose();
          }
          obj.material.dispose();
        }
      }
    });
  }
  bookItems = [];
  hitMeshes = [];
}

function buildBookshelf(books) {
  clearBookcase();
  const list = Array.isArray(books) ? books : [];
  shelfRowsCount = Math.max(2, Math.ceil(list.length / COLS_PER_ROW));
  const totalHeight = shelfRowsCount * ROW_SPACING + 1.2;

  // Back gallery cabinet wall
  const backWall = new THREE.Mesh(
    new THREE.PlaneGeometry(14, totalHeight + 8),
    backWallMat
  );
  backWall.position.set(0, -totalHeight * 0.35, -SHELF_DEPTH * 0.5 - 0.02);
  backWall.receiveShadow = true;
  bookcaseGroup.add(backWall);

  // Side bookcase walnut pillars
  const pillarGeo = new THREE.BoxGeometry(0.11, totalHeight + 0.5, SHELF_DEPTH + 0.06);
  const leftPillar = new THREE.Mesh(pillarGeo, sideFrameMat);
  leftPillar.position.set(-SHELF_WIDTH * 0.5 - 0.04, -((shelfRowsCount - 1) * ROW_SPACING) * 0.5 - 0.1, 0);
  leftPillar.castShadow = true;
  leftPillar.receiveShadow = true;
  bookcaseGroup.add(leftPillar);

  const rightPillar = new THREE.Mesh(pillarGeo, sideFrameMat);
  rightPillar.position.set(SHELF_WIDTH * 0.5 + 0.04, -((shelfRowsCount - 1) * ROW_SPACING) * 0.5 - 0.1, 0);
  rightPillar.castShadow = true;
  rightPillar.receiveShadow = true;
  bookcaseGroup.add(rightPillar);

  // Build each wooden shelf tier + standing 3D hardcover albums
  const shelfGeo = new THREE.BoxGeometry(SHELF_WIDTH, SHELF_THICK, SHELF_DEPTH);
  const lipGeo = new THREE.BoxGeometry(SHELF_WIDTH + 0.02, SHELF_THICK * 0.65, 0.024);
  const bracketGeo = new THREE.BoxGeometry(0.06, 0.14, SHELF_DEPTH * 0.55);

  for (let row = 0; row < shelfRowsCount; row++) {
    const shelfY = -row * ROW_SPACING;

    // Main 3D walnut plank
    const plank = new THREE.Mesh(shelfGeo, shelfWoodMat);
    plank.position.set(0, shelfY, 0);
    plank.castShadow = true;
    plank.receiveShadow = true;
    bookcaseGroup.add(plank);

    // Subtle front molding lip
    const lip = new THREE.Mesh(lipGeo, sideFrameMat);
    lip.position.set(0, shelfY - 0.008, SHELF_DEPTH * 0.5 + 0.01);
    lip.castShadow = true;
    lip.receiveShadow = true;
    bookcaseGroup.add(lip);

    // Under-shelf brackets
    const leftBracket = new THREE.Mesh(bracketGeo, bracketMat);
    leftBracket.position.set(-SHELF_WIDTH * 0.38, shelfY - SHELF_THICK * 0.5 - 0.07, -0.10);
    bookcaseGroup.add(leftBracket);
    const rightBracket = new THREE.Mesh(bracketGeo, bracketMat);
    rightBracket.position.set(SHELF_WIDTH * 0.38, shelfY - SHELF_THICK * 0.5 - 0.07, -0.10);
    bookcaseGroup.add(rightBracket);

    const rowBooks = list.slice(row * COLS_PER_ROW, (row + 1) * COLS_PER_ROW);
    rowBooks.forEach((bookData, colIdx) => {
      const bookD = THREE.MathUtils.clamp(0.11 + (bookData.pageCount || 4) * 0.011, 0.11, 0.22);
      const colOffset = (colIdx - 1) * 0.96;
      const shelfTopY = shelfY + SHELF_THICK * 0.5;
      const basePos = new THREE.Vector3(colOffset, shelfTopY + BOOK_H * 0.5 + 0.004, 0.04);
      const baseRotY = -0.26 + (colIdx - 1) * 0.06;

      const bookGroup = new THREE.Group();
      bookGroup.position.copy(basePos);
      bookGroup.rotation.y = baseRotY;
      bookGroup.rotation.x = -0.055; // Slight natural gallery lean back

      const coverMat = new THREE.MeshStandardMaterial({
        color: new THREE.Color(bookData.coverHex || '#D8CFC2'),
        roughness: 0.58,
        metalness: 0.04,
      });
      const spineMat = new THREE.MeshStandardMaterial({
        color: new THREE.Color(bookData.spineHex || '#8C6D4F'),
        roughness: 0.54,
        metalness: 0.06,
      });
      const frontCoverTex = loadCoverTexture(bookData.coverUrl, bookData.title, bookData.coverHex);
      const frontFaceMat = new THREE.MeshStandardMaterial({
        map: frontCoverTex,
        roughness: 0.46,
        metalness: 0.04,
      });

      // Back hardcover board
      const backBoard = new THREE.Mesh(
        new THREE.BoxGeometry(BOOK_W, BOOK_H, 0.022),
        coverMat
      );
      backBoard.position.z = -bookD * 0.5;
      backBoard.castShadow = true;
      backBoard.receiveShadow = true;
      bookGroup.add(backBoard);

      // Thick ivory paper block recessed inside hardcover rim
      const pagesMesh = new THREE.Mesh(
        new THREE.BoxGeometry(BOOK_W - 0.042, BOOK_H - 0.048, bookD - 0.028),
        paperBlockMat
      );
      pagesMesh.position.set(0.008, 0, 0);
      pagesMesh.castShadow = true;
      pagesMesh.receiveShadow = true;
      bookGroup.add(pagesMesh);

      // Rounded 3D Spine on left (-X)
      const spineMesh = new THREE.Mesh(
        new THREE.BoxGeometry(0.030, BOOK_H, bookD + 0.022),
        spineMat
      );
      spineMesh.position.set(-BOOK_W * 0.5 + 0.01, 0, 0);
      spineMesh.castShadow = true;
      spineMesh.receiveShadow = true;
      bookGroup.add(spineMesh);

      // Front hardcover board with hinge pivot at left spine so tapping opens it slightly!
      const frontPivot = new THREE.Group();
      frontPivot.position.set(-BOOK_W * 0.5, 0, bookD * 0.5);
      const frontMaterials = [
        coverMat, coverMat, coverMat, coverMat, frontFaceMat, coverMat
      ];
      const frontBoard = new THREE.Mesh(
        new THREE.BoxGeometry(BOOK_W, BOOK_H, 0.022),
        frontMaterials
      );
      frontBoard.position.set(BOOK_W * 0.5, 0, 0);
      frontBoard.castShadow = true;
      frontBoard.receiveShadow = true;
      frontPivot.add(frontBoard);
      bookGroup.add(frontPivot);

      // Invisible enlarged hit box for easy tapping
      const hitMesh = new THREE.Mesh(
        new THREE.BoxGeometry(BOOK_W + 0.08, BOOK_H + 0.08, bookD + 0.10),
        new THREE.MeshBasicMaterial({ visible: false })
      );
      hitMesh.userData = { bookId: bookData.id };
      bookGroup.add(hitMesh);
      hitMeshes.push(hitMesh);

      bookcaseGroup.add(bookGroup);
      bookItems.push({
        bookId: bookData.id,
        group: bookGroup,
        frontPivot,
        basePos,
        baseRotY,
        selectAnim: 0,
        isOpening: false,
      });
    });
  }

  maxScrollY = Math.max(0, (shelfRowsCount - 2) * ROW_SPACING + 0.35);
  targetScrollY = THREE.MathUtils.clamp(targetScrollY, 0, maxScrollY);
  currentScrollY = targetScrollY;
  updateCameraFraming();
}

function getBaseCameraDist() {
  const w = Math.max(window.innerWidth, 1);
  const h = Math.max(window.innerHeight, 1);
  const aspect = w / h;
  camera.fov = aspect < 0.85 ? 42 : 36;
  camera.aspect = aspect;
  camera.updateProjectionMatrix();

  const tanHalfV = Math.tan(THREE.MathUtils.degToRad(camera.fov * 0.5));
  const tanHalfH = tanHalfV * aspect;
  const targetSpanX = 3.55;
  const targetSpanY = 3.10;
  const distW = (targetSpanX * 0.5) / Math.max(tanHalfH, 0.05);
  const distH = (targetSpanY * 0.5) / Math.max(tanHalfV, 0.05);
  return Math.max(distW, distH, 4.4);
}

function updateCameraFraming() {
  const baseDist = getBaseCameraDist();
  const focusY = 0.28 - currentScrollY;
  const phi = THREE.MathUtils.degToRad(90 - currentPitchDeg);
  const theta = THREE.MathUtils.degToRad(currentYawDeg);
  const sph = new THREE.Spherical(baseDist, phi, theta);
  const offset = new THREE.Vector3().setFromSpherical(sph);
  camera.position.set(offset.x, focusY + offset.y, offset.z);
  camera.lookAt(0, focusY, 0);
}

updateCameraFraming();

// Touch & pointer handling (tap book, long-press book, scroll shelves, 3D tilt)
const raycaster = new THREE.Raycaster();
const pointerNDC = new THREE.Vector2();
let activePointer = null;
let longPressTimer = null;

function raycastBook(clientX, clientY) {
  const rect = renderer.domElement.getBoundingClientRect();
  pointerNDC.x = ((clientX - rect.left) / rect.width) * 2 - 1;
  pointerNDC.y = -((clientY - rect.top) / rect.height) * 2 + 1;
  raycaster.setFromCamera(pointerNDC, camera);
  const hits = raycaster.intersectObjects(hitMeshes, false);
  return hits.length > 0 ? hits[0].object.userData.bookId : null;
}

renderer.domElement.addEventListener('pointerdown', (e) => {
  if (!e.isPrimary) return;
  const hitBookId = raycastBook(e.clientX, e.clientY);
  activePointer = {
    pointerId: e.pointerId,
    startX: e.clientX,
    startY: e.clientY,
    lastX: e.clientX,
    lastY: e.clientY,
    moved: false,
    hitBookId,
    longPressTriggered: false,
  };

  if (longPressTimer) clearTimeout(longPressTimer);
  if (hitBookId != null) {
    longPressTimer = setTimeout(() => {
      if (activePointer && !activePointer.moved && activePointer.hitBookId === hitBookId) {
        activePointer.longPressTriggered = true;
        if (window.AndroidShelfBridge && window.AndroidShelfBridge.onBookLongPressed) {
          window.AndroidShelfBridge.onBookLongPressed(hitBookId);
        }
      }
    }, 480);
  }
});

renderer.domElement.addEventListener('pointermove', (e) => {
  if (!activePointer || e.pointerId !== activePointer.pointerId) return;
  const totalDx = e.clientX - activePointer.startX;
  const totalDy = e.clientY - activePointer.startY;
  if (Math.abs(totalDx) > 8 || Math.abs(totalDy) > 8) {
    activePointer.moved = true;
    if (longPressTimer) {
      clearTimeout(longPressTimer);
      longPressTimer = null;
    }
  }

  const dx = e.clientX - activePointer.lastX;
  const dy = e.clientY - activePointer.lastY;
  activePointer.lastX = e.clientX;
  activePointer.lastY = e.clientY;

  // Horizontal drag rotates the 3D bookcase perspective; vertical drag scrolls shelf tiers
  targetYawDeg = THREE.MathUtils.clamp(targetYawDeg + dx * 0.14, -22, 22);
  targetScrollY = THREE.MathUtils.clamp(targetScrollY - dy * 0.0085, 0, maxScrollY);
  targetPitchDeg = THREE.MathUtils.clamp(targetPitchDeg + dy * 0.018, 4, 18);
});

function handlePointerUp(e) {
  if (longPressTimer) {
    clearTimeout(longPressTimer);
    longPressTimer = null;
  }
  if (!activePointer || e.pointerId !== activePointer.pointerId) return;

  if (!activePointer.moved && !activePointer.longPressTriggered && activePointer.hitBookId != null) {
    const tappedId = activePointer.hitBookId;
    const item = bookItems.find((b) => b.bookId === tappedId);
    if (item) {
      item.isOpening = true;
    }
    if (window.AndroidShelfBridge && window.AndroidShelfBridge.onBookTapped) {
      window.AndroidShelfBridge.onBookTapped(tappedId);
    }
  }
  activePointer = null;
}

renderer.domElement.addEventListener('pointerup', handlePointerUp);
renderer.domElement.addEventListener('pointercancel', () => {
  if (longPressTimer) {
    clearTimeout(longPressTimer);
    longPressTimer = null;
  }
  activePointer = null;
});

window.addEventListener('resize', () => {
  renderer.setSize(window.innerWidth, window.innerHeight);
  updateCameraFraming();
});

const clock = new THREE.Clock();

function animate() {
  requestAnimationFrame(animate);
  const delta = Math.min(clock.getDelta(), 0.05);
  const smooth = 1 - Math.exp(-10 * delta);

  currentScrollY += (targetScrollY - currentScrollY) * smooth;
  currentYawDeg += (targetYawDeg - currentYawDeg) * smooth;
  currentPitchDeg += (targetPitchDeg - currentPitchDeg) * smooth;

  // Gently ease yaw back slightly when user releases so shelf stays balanced
  if (!activePointer) {
    targetYawDeg += (-6 - targetYawDeg) * (1 - Math.exp(-0.9 * delta));
    targetPitchDeg += (10 - targetPitchDeg) * (1 - Math.exp(-0.9 * delta));
  }

  for (let i = 0; i < bookItems.length; i++) {
    const b = bookItems[i];
    const targetAnim = b.isOpening ? 1 : 0;
    b.selectAnim += (targetAnim - b.selectAnim) * (1 - Math.exp(-14 * delta));
    b.group.position.z = b.basePos.z + b.selectAnim * 0.42;
    b.group.position.y = b.basePos.y + b.selectAnim * 0.08;
    b.group.rotation.y = b.baseRotY * (1 - b.selectAnim * 0.85);
    b.frontPivot.rotation.y = -b.selectAnim * 0.62;
  }

  updateCameraFraming();
  renderer.render(scene, camera);
}
animate();

window.MemoryShelf3D = {
  setBooks(booksJson, darkTheme) {
    applyThemeColors(darkTheme);
    const books = typeof booksJson === 'string' ? JSON.parse(booksJson) : booksJson;
    buildBookshelf(books);
  },
  resetSelection() {
    bookItems.forEach((b) => {
      b.isOpening = false;
    });
  },
  setTheme(darkTheme) {
    applyThemeColors(darkTheme);
  },
};

if (window.AndroidShelfBridge && window.AndroidShelfBridge.onShelfReady) {
  window.AndroidShelfBridge.onShelfReady();
}
