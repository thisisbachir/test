<?php
/*
 * BaxMax cloud sync. Upload this folder to your Hostinger site (e.g. public_html/baxmax).
 *
 * It keeps one encrypted copy of your app data plus older versions. The phone encrypts
 * everything with your passphrase before sending, so this server only ever holds
 * scrambled bytes and never sees the passphrase. The first phone that connects becomes
 * the owner; to start over, delete the data folder.
 */
declare(strict_types=1);

const KEEP_VERSIONS = 20;
const MAX_BYTES = 25 * 1024 * 1024;
const MAX_FAILS_PER_HOUR = 20;

$dir = __DIR__ . '/data';

header('Content-Type: application/json');
header('Cache-Control: no-store');
header('X-Content-Type-Options: nosniff');
header('X-Robots-Tag: noindex');

function out(int $code, array $body): void
{
    http_response_code($code);
    echo json_encode($body);
    exit;
}

function readJson(string $file, array $default): array
{
    if (!is_file($file)) return $default;
    $v = json_decode((string)file_get_contents($file), true);
    return is_array($v) ? $v : $default;
}

function writeJson(string $file, array $value): void
{
    $tmp = $file . '.tmp';
    file_put_contents($tmp, json_encode($value), LOCK_EX);
    rename($tmp, $file);
}

// Storage folder, closed to the web.
if (!is_dir($dir) && !mkdir($dir, 0700, true)) out(500, ['error' => 'Cannot create the data folder. Check folder permissions.']);
if (!is_file("$dir/.htaccess")) {
    file_put_contents("$dir/.htaccess", "<IfModule mod_authz_core.c>\nRequire all denied\n</IfModule>\n<IfModule !mod_authz_core.c>\nDeny from all\n</IfModule>\n");
}
if (!is_file("$dir/index.html")) file_put_contents("$dir/index.html", '');

$action = $_GET['a'] ?? '';
if ($action === 'ping') out(200, ['ok' => true, 'app' => 'baxmax-sync', 'version' => 1]);

// One lock for everything that reads or changes state.
$lock = fopen("$dir/.lock", 'c');
flock($lock, LOCK_EX);

// Slow down guessing: too many wrong tokens from one address in an hour get refused.
$who = hash('sha256', (string)($_SERVER['REMOTE_ADDR'] ?? ''));
$now = time();
$fails = readJson("$dir/fails.json", []);
foreach ($fails as $k => $times) {
    $fails[$k] = array_values(array_filter((array)$times, fn($t) => $t > $now - 3600));
    if (!$fails[$k]) unset($fails[$k]);
}
if (count($fails[$who] ?? []) >= MAX_FAILS_PER_HOUR) out(429, ['error' => 'Too many wrong attempts. Try again in an hour.']);

function deny(string $dir, array $fails, string $who, int $now): void
{
    $fails[$who][] = $now;
    writeJson("$dir/fails.json", $fails);
    out(401, ['error' => 'Wrong passphrase for this server.']);
}

$token = (string)($_SERVER['HTTP_X_BAXMAX_TOKEN'] ?? '');
if (!preg_match('/^[A-Za-z0-9_-]{43}$/', $token)) deny($dir, $fails, $who, $now);
$hash = hash('sha256', $token);

$owner = readJson("$dir/owner.json", []);
if (!isset($owner['hash'])) {
    if ($action !== 'hello') out(404, ['error' => 'Not set up yet. Connect from the app first.']);
    writeJson("$dir/owner.json", ['hash' => $hash, 'since' => $now]);
} elseif (!hash_equals((string)$owner['hash'], $hash)) {
    deny($dir, $fails, $who, $now);
}

$state = readJson("$dir/state.json", ['rev' => 0, 'updated' => 0, 'size' => 0, 'versions' => []]);

switch ($action) {
    case 'hello':
    case 'meta':
        out(200, $state);

    case 'get':
        $rev = isset($_GET['rev']) ? (int)$_GET['rev'] : (int)$state['rev'];
        $file = "$dir/v$rev.bin";
        if ($rev <= 0 || !is_file($file)) out(404, ['error' => 'No such version.']);
        header('Content-Type: application/octet-stream');
        header('X-Rev: ' . $rev);
        header('Content-Length: ' . filesize($file));
        readfile($file);
        exit;

    case 'put':
        if ($_SERVER['REQUEST_METHOD'] !== 'POST') out(405, ['error' => 'POST only.']);
        $base = (int)($_GET['base'] ?? -1);
        if ($base !== (int)$state['rev']) out(409, ['error' => 'Changed elsewhere.'] + $state);
        $body = file_get_contents('php://input');
        $size = strlen((string)$body);
        if ($size < 32 || substr((string)$body, 0, 4) !== 'BXS1') out(400, ['error' => 'Not a BaxMax backup.']);
        if ($size > MAX_BYTES) out(413, ['error' => 'Backup too large.']);
        $rev = (int)$state['rev'] + 1;
        $tmp = "$dir/v$rev.bin.tmp";
        if (file_put_contents($tmp, $body) !== $size) out(500, ['error' => 'Could not save. Is the disk full?']);
        rename($tmp, "$dir/v$rev.bin");
        $versions = $state['versions'];
        $versions[] = ['rev' => $rev, 'updated' => $now, 'size' => $size];
        while (count($versions) > KEEP_VERSIONS) {
            $old = array_shift($versions);
            @unlink("$dir/v{$old['rev']}.bin");
        }
        $state = ['rev' => $rev, 'updated' => $now, 'size' => $size, 'versions' => $versions];
        writeJson("$dir/state.json", $state);
        out(200, $state);

    default:
        out(400, ['error' => 'Unknown action.']);
}
