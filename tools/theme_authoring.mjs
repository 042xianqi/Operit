import { readFile, writeFile, mkdir, lstat } from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { createHash } from "node:crypto";
import { execFileSync } from "node:child_process";

const root = fileURLToPath(new URL("../", import.meta.url));
const examples = "plugins/examples/theme-script/";
const protocol = "docs/doc-src/feature-protocol/";
const files = new Map([
    [examples + "README.md", "README.md"],
    ...["theme_authoring_guide.md", "theme_script_api.md", "theme_settings_reference.md",
        "theme_foundation_extensions.md", "theme_capabilities.md", "theme_source_acceptance.md", "theme_source_assistance.md", "theme_viewport.md"].map(name => [protocol + name, name]),
    [protocol + "theme_acceptance_checklist.md", "acceptance-current.md"],
    ["docs/TODO/feat/theme-script-api/03-verification.md", "verification-current.md"],
    ["docs/TODO/feat/theme-viewport/02-verification.md", "viewport-verification.md"],
    ...["oktheme.d.ts", "minimal.ts", "interaction.ts", "foundation.js", "capabilities.js", "viewport.js", "message-text-decorators.js",
        "starter/README.md", "starter/manifest.json", "starter/theme.json", "starter/assets/main.js"]
        .map(name => [examples + name, name]),
]);

const read = name => readFile(path.join(root, name), "utf8");
const quotedStrings = text => [...text.matchAll(/"([^"\n]+)"/g)].map(match => match[1]);

// 目标集合只包含字符串字面量，截取当前 setOf，不跨入后续集合。
function kotlinSet(source, name) {
    const match = new RegExp("\\bval\\s+" + name + "\\s*=\\s*setOf\\s*\\(").exec(source);
    if (!match) throw new Error("未找到 Kotlin 集合: " + name);
    const end = source.indexOf(")", match.index + match[0].length);
    if (end < 0) throw new Error("集合未闭合: " + name);
    return quotedStrings(source.slice(match.index + match[0].length, end));
}

function typeUnion(source, name) {
    const match = new RegExp("export type " + name + "\\s*=([\\s\\S]*?);").exec(source);
    if (!match) throw new Error("未找到 TypeScript 类型: " + name);
    return quotedStrings(match[1]);
}

function sameSet(name, actual, expected) {
    const missing = expected.filter(value => !actual.includes(value));
    const extra = actual.filter(value => !expected.includes(value));
    if (missing.length || extra.length || new Set(actual).size !== actual.length) {
        throw new Error(name + " 与运行时不一致: " + JSON.stringify({missing, extra}));
    }
}

function constant(source, name) {
    const match = new RegExp("const val " + name + " = ([^\\n]+)").exec(source);
    if (!match || !/^[\d_* .fL]+$/.test(match[1])) throw new Error("无法读取常量: " + name);
    return match[1].split("*").map(value => Number(value.trim().replace(/[_fL]/g, ""))).reduce((a, b) => a * b, 1);
}

function markdownTarget(source, target) {
    const [filename, ...anchor] = target.split("#");
    return {filename: path.posix.normalize(path.posix.join(path.posix.dirname(source), decodeURIComponent(filename))),
        anchor: anchor.length ? "#" + anchor.join("#") : ""};
}

async function inventory() {
    const contract = await read("app/src/main/java/com/ai/assistance/operit/data/theme/script/ThemeScriptContract.kt");
    const styles = await read("app/src/main/java/com/ai/assistance/operit/data/theme/script/ThemeStyleTargets.kt");
    const declaration = await read(examples + "oktheme.d.ts");
    const schema = await read("app/src/main/java/com/ai/assistance/operit/data/themesharing/ThemeTransferSchema.kt");
    const archive = await read("app/src/main/java/com/ai/assistance/operit/data/themesharing/ThemeArchive.kt");
    const commonSurfaces = [...kotlinSet(contract, "surfaceIds"), ...kotlinSet(contract, "popupSurfaceIds")];
    const actions = kotlinSet(contract, "actionButtonIds");
    const pages = kotlinSet(styles, "pageIds");
    const icons = kotlinSet(contract, "iconIds");
    const colorTokens = kotlinSet(contract, "colorTokens");
    const textRoles = kotlinSet(styles, "textRoles");
    const semanticText = quotedStrings(styles.slice(styles.indexOf("val textIds =")));
    sameSet("SurfaceId", typeUnion(declaration, "SurfaceId"), commonSurfaces);
    sameSet("PageId", typeUnion(declaration, "PageId"), pages);
    sameSet("IconId", typeUnion(declaration, "IconId"), icons);
    sameSet("ActionButtonId", icons.filter(id => id !== "navigation.item"), actions);
    sameSet("ColorToken", typeUnion(declaration, "ColorToken"), colorTokens);
    sameSet("TextTarget", typeUnion(declaration, "TextTarget"), [...textRoles, ...semanticText]);
    const settings = Object.fromEntries(["string", "boolean", "int", "float"].map(type => [type, kotlinSet(schema, type + "Keys")]));
    settings.string = settings.string.filter(key => !key.endsWith("_uri") && !key.endsWith("_path") && key !== "custom_chat_title");
    const reference = await read(protocol + "theme_settings_reference.md");
    for (const key of Object.values(settings).flat()) {
        if (!reference.includes("`" + key + "`")) throw new Error("设置参考漏项: " + key);
    }
    const limits = Object.fromEntries(["MAX_SOURCE_BYTES", "MAX_RESULT_BYTES", "MAX_MANIFEST_BYTES", "MAX_ASSETS",
        "MAX_ASSET_BYTES", "MAX_BUNDLE_BYTES", "MAX_SVG_BYTES", "MAX_BITMAP_PIXELS", "MAX_BLUR_DP", "MAX_BACKGROUND_BLUR_DP"]
        .map(name => [name, constant(contract, name)]));
    const rootDepth = /depth <= ThemeScriptContract.MAX_JSON_DEPTH \+ (\d+)/.exec(schema);
    if (!rootDepth) throw new Error("无法读取完整主题的深度上限");
    limits.MAX_SCRIPT_JSON_DEPTH = constant(contract, "MAX_JSON_DEPTH");
    limits.MAX_ROOT_JSON_DEPTH = limits.MAX_SCRIPT_JSON_DEPTH + Number(rootDepth[1]);
    limits.MAX_PACKAGE_JSON_BYTES = constant(schema, "MAX_PACKAGE_JSON_BYTES");
    limits.MAX_ARCHIVE_BYTES = constant(archive, "MAX_ARCHIVE_BYTES");
    limits.MAX_ARCHIVE_ENTRIES = constant(archive, "MAX_ENTRIES");
    const viewportModel = await read("app/src/main/java/com/ai/assistance/operit/data/theme/script/ThemeScriptViewport.kt");
    const viewportDeclaration = /export interface ThemeViewport \{([\s\S]*?)\}/.exec(declaration);
    if (!viewportDeclaration) throw new Error("缺少 ThemeViewport 类型声明");
    const viewportFields = [...viewportDeclaration[1].matchAll(/readonly\s+(\w+)\s*:/g)].map(match => match[1]);
    const modelFields = [...viewportModel.slice(0, viewportModel.indexOf(") {"))
        .matchAll(/val\s+(\w+)\s*:/g)].map(match => match[1]);
    sameSet("ThemeViewport", viewportFields, modelFields);
    const viewport = {documentation: "theme_viewport.md", example: "viewport.js", readonly: true, fields: viewportFields,
        widthSizeClasses: {compact: {belowDp: constant(viewportModel, "MEDIUM_MIN_WIDTH_DP")},
            medium: {fromDp: constant(viewportModel, "MEDIUM_MIN_WIDTH_DP"), belowDp: constant(viewportModel, "EXPANDED_MIN_WIDTH_DP")},
            expanded: {fromDp: constant(viewportModel, "EXPANDED_MIN_WIDTH_DP")}},
        fontScaleSource: "Android system font scale", densityUnit: "px/dp"};
    return {apiVersion: 1, commonSurfaces, actions, pages, icons, colorTokens, textRoles, semanticText, settings, limits, viewport,
        sourceAssistance: {documentation: "theme_source_assistance.md", json: ["diagnostics", "fields", "targets", "enums", "imported-assets"], commonJs: "QuickJS compile-only diagnostics", commonJsCompletion: "installed context member completions", editor: "shared workspace editor", completionInteraction: ["cursor popup", "touch", "up/down", "Enter", "Tab", "Escape", "Ctrl+Space"], jsonFormatting: "shared edit menu; one undo", bracketMatching: "shared structural brackets; highlight and jump", braceCompletion: "single typed { then Enter; configured indentation; one undo", projectOptions: "source edit menu", capabilityPanel: "installed application models and Android SDK", minimumBlurSdk: 31}};
}

async function checkSources(catalog) {
    let links = 0;
    let jsonBlocks = 0;
    for (const source of files.keys()) {
        const text = await read(source);
        if (text.includes("\ufffd") || text.includes("\u0000")) throw new Error("文件含异常字符: " + source);
        if (source.endsWith(".json")) JSON.parse(text);
        if (source.endsWith(".js")) execFileSync(process.execPath, ["--check", path.join(root, source)], {stdio: "pipe"});
        if (!source.endsWith(".md")) continue;
        for (const match of text.matchAll(/```json\s*\n([\s\S]*?)```/g)) {
            JSON.parse(match[1]);
            jsonBlocks++;
        }
        for (const match of text.matchAll(/\[[^\]\n]*\]\(([^)\s]+)\)/g)) {
            if (/^(?:[a-z]+:|#)/i.test(match[1])) continue;
            const {filename} = markdownTarget(source, match[1]);
            await lstat(path.join(root, filename));
            links++;
        }
    }
    const theme = JSON.parse(await read(examples + "starter/theme.json"));
    const manifest = JSON.parse(await read(examples + "starter/manifest.json"));
    if (JSON.stringify(theme) !== JSON.stringify(manifest.appearance)) throw new Error("入门外观与清单不一致");
    for (const surface of Object.keys(theme.surfaces)) {
        if (!catalog.commonSurfaces.includes(surface)) throw new Error("入门工程使用未知区域: " + surface);
    }
    return {files: files.size, markdownLinks: links, jsonBlocks, targetSetsMatch: true, starterAppearanceMatches: true,
        javascriptSyntaxChecked: true, renderExecuted: false, androidBuildOrTestsRun: false};
}

function rewriteLinks(text, source, revision) {
    return text.replace(/(\[[^\]\n]*\]\()([^)\s]+)(\))/g, (all, before, target, after) => {
        if (/^(?:[a-z]+:|#)/i.test(target)) return all;
        const {filename, anchor} = markdownTarget(source, target);
        const destination = files.get(filename);
        const link = destination ? path.posix.relative(path.posix.dirname(files.get(source)), destination) + anchor
            : "https://github.com/3316891527/Operit/blob/" + revision + "/" + filename + anchor;
        return before + link + after;
    });
}

async function exportBundle(output, revision, catalog, checks) {
    await mkdir(output, {recursive: false});
    const hashes = {};
    const write = async (name, bytes) => {
        await mkdir(path.dirname(path.join(output, name)), {recursive: true});
        await writeFile(path.join(output, name), bytes);
        hashes[name] = createHash("sha256").update(bytes).digest("hex");
    };
    for (const [source, name] of files) {
        const text = await read(source);
        await write(name, source.endsWith(".md") ? rewriteLinks(text, source, revision) : text);
    }
    await write("capabilities.json", JSON.stringify(catalog, null, 2) + "\n");
    await write("export-info.json", JSON.stringify({sourceRevision: revision, generatedAt: new Date().toISOString(),
        checks, deviceVerification: "未执行；静态核对不表示 Android 运行通过"}, null, 2) + "\n");
    await writeFile(path.join(output, "checksums.json"), JSON.stringify(hashes, null, 2) + "\n");
    return Object.keys(hashes).length;
}

async function main() {
    let output;
    let revision;
    const args = process.argv.slice(2);
    for (let i = 0; i < args.length; i++) {
        if (args[i] === "--check") continue;
        if (args[i] === "--output" && args[i + 1]) output = path.resolve(args[++i]);
        else if (args[i] === "--revision" && args[i + 1]) revision = args[++i];
        else throw new Error("用法: node tools/theme_authoring.mjs --check [--output 新目录] [--revision 提交SHA]");
    }
    if (output) {
        const exists = await lstat(output).then(() => true, error => { if (error.code === "ENOENT") return false; throw error; });
        if (exists) throw new Error("导出目录已存在，请指定新路径以保留原资料: " + output);
    }
    const catalog = await inventory();
    const checks = await checkSources(catalog);
    const counts = {surfaces: catalog.commonSurfaces.length, actions: catalog.actions.length, pages: catalog.pages.length,
        icons: catalog.icons.length, colors: catalog.colorTokens.length, textTargets: catalog.textRoles.length + catalog.semanticText.length};
    if (output) {
        if (revision === undefined) revision = execFileSync("git", ["rev-parse", "HEAD"], {cwd: root, encoding: "utf8"}).trim();
        if (!/^[0-9a-f]{40}$/.test(revision)) throw new Error("来源必须是完整提交 SHA");
        await exportBundle(output, revision, catalog, checks);
    }
    console.log(JSON.stringify({counts, checks, output}, null, 2));
}

main().catch(error => { console.error(error.message); process.exitCode = 1; });
