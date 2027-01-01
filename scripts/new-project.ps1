[CmdletBinding(SupportsShouldProcess = $true)]
param(
    [Parameter(Mandatory = $true)]
    [string]$ArtifactId,

    [Parameter(Mandatory = $true)]
    [string]$PackageName,

    [Parameter(Mandatory = $true)]
    [string]$TargetDirectory,

    [string]$GroupId = "com.hpny",

    [string]$FrameworkVersion = "3.0.0"
)

$ErrorActionPreference = "Stop"

if ($WhatIfPreference) {
    Write-Host "[WhatIf] 仅演示，不会创建目录或写入任何文件。"
    Write-Host "ArtifactId=$ArtifactId  PackageName=$PackageName  GroupId=$GroupId  FrameworkVersion=$FrameworkVersion"
    Write-Host "目标目录=$TargetDirectory"
    Write-Host "将生成：pom.xml、src/main/java、src/main/resources、src/test、README.md"
    return
}

if ($ArtifactId -notmatch '^[a-z][a-z0-9-]*$') {
    throw "ArtifactId 必须以小写字母开头，且只能包含小写字母、数字和连字符，例如 order-service"
}
if ($PackageName -notmatch '^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$') {
    throw "PackageName 必须是合法的小写包名，例如 com.example.orders"
}
if ($GroupId -notmatch '^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$') {
    throw "GroupId 必须是合法的 Maven groupId，例如 com.example"
}

$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$frameworkRoot = Split-Path -Parent $scriptDir
$templateRoot = Join-Path $frameworkRoot "examples\demo-app"
$pomTemplate = Join-Path $scriptDir "templates\pom.xml.tpl"
if (-not (Test-Path -LiteralPath $templateRoot)) {
    throw "找不到示例模板目录: $templateRoot"
}
if (-not (Test-Path -LiteralPath $pomTemplate)) {
    throw "找不到 POM 模板: $pomTemplate"
}

if ([System.IO.Path]::IsPathRooted($TargetDirectory)) {
    $target = [System.IO.Path]::GetFullPath($TargetDirectory)
} else {
    $target = [System.IO.Path]::GetFullPath((Join-Path (Get-Location).Path $TargetDirectory))
}

if (Test-Path -LiteralPath $target) {
    $existing = @(Get-ChildItem -LiteralPath $target -Force)
    if ($existing.Count -gt 0) {
        throw "目标目录已存在且非空: $target。请换一个不存在的目录。"
    }
} else {
    [void](New-Item -ItemType Directory -Path $target -Force)
}

$appName = (@($ArtifactId -split '[^A-Za-z0-9]+') |
    Where-Object { $_ } |
    ForEach-Object { $_.Substring(0, 1).ToUpperInvariant() + $_.Substring(1) }) -join ''
$appClass = $appName + "Application"
$oldPackage = "com.hpny.framework.example"
$oldRelativePath = $oldPackage -replace '\.', '\'
$newRelativePath = $PackageName -replace '\.', '\'
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

function Write-Utf8File {
    param([string]$Path, [string]$Content)
    [System.IO.File]::WriteAllText($Path, $Content, $utf8NoBom)
}

# 1. 复制资源文件（application.yml、logback-spring.xml 等）
foreach ($resourceSet in @("src\main\resources", "src\test\resources")) {
    $source = Join-Path $templateRoot $resourceSet
    if (Test-Path -LiteralPath $source) {
        $destination = Join-Path $target $resourceSet
        $parent = Split-Path -Parent $destination
        [void](New-Item -ItemType Directory -Path $parent -Force)
        Copy-Item -LiteralPath $source -Destination $destination -Recurse -Force
    }
}

# 2. 复制 Java 源码并重写包路径、启动类名
foreach ($sourceSet in @("src\main\java", "src\test\java")) {
    $sourceBase = Join-Path $templateRoot (Join-Path $sourceSet $oldRelativePath)
    if (-not (Test-Path -LiteralPath $sourceBase)) {
        continue
    }
    $destinationBase = Join-Path $target (Join-Path $sourceSet $newRelativePath)
    Get-ChildItem -LiteralPath $sourceBase -Recurse -File | ForEach-Object {
        $relativePath = $_.FullName.Substring($sourceBase.Length).TrimStart('\')
        $relativeDir = Split-Path -Parent $relativePath
        $newFileName = $_.Name.Replace("DemoApplication", $appClass)
        if ($relativeDir) {
            $destinationDir = Join-Path $destinationBase $relativeDir
        } else {
            $destinationDir = $destinationBase
        }
        [void](New-Item -ItemType Directory -Path $destinationDir -Force)
        $content = [System.IO.File]::ReadAllText($_.FullName, [System.Text.Encoding]::UTF8)
        $content = $content.Replace($oldPackage, $PackageName).Replace("DemoApplication", $appClass)
        Write-Utf8File -Path (Join-Path $destinationDir $newFileName) -Content $content
    }
}

# 3. 更新应用名与生成独立的 POM
$applicationYml = Join-Path $target "src\main\resources\application.yml"
$ymlContent = [System.IO.File]::ReadAllText($applicationYml, [System.Text.Encoding]::UTF8)
$ymlContent = $ymlContent -replace '(?m)^(\s*name:\s*)framework-example\s*$', ('$1' + $ArtifactId)
Write-Utf8File -Path $applicationYml -Content $ymlContent

$pomContent = [System.IO.File]::ReadAllText($pomTemplate, [System.Text.Encoding]::UTF8)
$pomContent = $pomContent.Replace('{{GROUP_ID}}', $GroupId).Replace('{{ARTIFACT_ID}}', $ArtifactId).Replace('{{FRAMEWORK_VERSION}}', $FrameworkVersion)
Write-Utf8File -Path (Join-Path $target "pom.xml") -Content $pomContent

$readme = @'
# {{ARTIFACT_ID}}

基于 `project-framework` 生成的 Spring Boot 3 / Java 17 项目骨架。

## 启动

本骨架依赖 `com.hpny:framework-spring-boot-starter:{{FRAMEWORK_VERSION}}`，首次构建前需要框架已安装到本地仓库：

```powershell
cd <基座仓库根目录>
./mvnw install -DskipTests

cd <本项目目录>
mvn test
mvn spring-boot:run
```

访问 `http://localhost:8080/api/demo/hello?name=demo`。

## 下一步

1. 修改 `src/main/resources/application.yml` 中的端口、应用名和日志配置。
2. 在 `{{PACKAGE_NAME}}` 下按 `web / service / repository / entity / model` 分层编写业务代码。
3. 示例中的 `DemoController`、`EchoRequest` 与对应测试仅用于演示，可直接删除。
4. 启用 JWT 前先设置环境变量：`framework.jwt.enabled=true` 与 Base64 编码的 `framework.jwt.secret`（至少 32 字节随机密钥）。
5. 若框架升级，通过 `pom.xml` 中的 `framework.version` 切换版本。
6. 建议在新仓库中添加 `.gitignore`（`target/`、`logs/`、`*.log`），避免把构建产物与日志提交进版本库。

## 说明

- 统一响应：`ApiResponse<T>`（`code / message / result`）。
- 日志：在 Controller 方法或类上添加 `@ApiLog`；密码、令牌、身份证号等字段自动脱敏。
- 异常：抛出 `BusinessException(ErrorCode)`，由全局异常处理统一转换。
- Redis：注入 `RedisUtils`；方法防重提交使用 `@RequestLock` + `@RequestKeyParam`。
- 映射：已预置 MapStruct 1.6.3（`@Mapper(componentModel = "spring")` 可直接编译）与 Lombok；`maven-compiler-plugin` 的 `annotationProcessorPaths` 顺序为 lombok、lombok-mapstruct-binding、mapstruct-processor，不要调换。示例见 `mapper.EchoMapper`。
- 若不需要 MapStruct / Lombok，删除 pom.xml 中对应依赖、`annotationProcessorPaths` 配置与示例 mapper 即可；新增其它注解处理器时必须一并加入 `annotationProcessorPaths`。
'@
$readme = $readme.Replace('{{ARTIFACT_ID}}', $ArtifactId).Replace('{{PACKAGE_NAME}}', $PackageName).Replace('{{FRAMEWORK_VERSION}}', $FrameworkVersion)
Write-Utf8File -Path (Join-Path $target "README.md") -Content $readme

Write-Host "已创建项目：$target"
Write-Host "启动类：$appClass（包 $PackageName）"
Write-Host "下一步：cd `"$target`"; mvn test; mvn spring-boot:run"
