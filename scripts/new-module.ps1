<#
.SYNOPSIS
    在 project-framework 多模块仓库中生成业务模块骨架，并可选注册到根 POM。

.DESCRIPTION
    在当前仓库的模块目录（默认 modules/<artifactId>）下生成可直接独立启动、也可改造为库模块的业务模块：
      - pom.xml（继承 com.hpny:project-framework，relativePath 按模块目录相对仓库根的深度计算）
      - src/main/java/<package>/<AppClass>Application.java（@SpringBootApplication 业务模块入口）
      - src/main/resources/application.yml（端口与应用名）
      - README.md（根 POM 注册方式、被 application 模块依赖的方式与库模块改造说明）

    -RegisterModule 为 true（默认）时，会把 <module> 追加到根 pom.xml 的 <modules> 中 </modules> 之前；
    已存在同名 <module> 时跳过（幂等）。生成的所有文件均使用 UTF-8 无 BOM 写出。
    写入过程失败时，会删除本次生成的文件并恢复根 pom.xml，然后抛出错误。

    支持 -WhatIf：只打印将要执行的操作，不写入任何文件、不修改根 pom.xml。

.PARAMETER ArtifactId
    Maven artifactId，小写字母开头，仅允许小写字母、数字和连字符，例如 order-service。

.PARAMETER PackageName
    基础包名，小写合法包名，例如 com.hpny.orders。

.PARAMETER ModuleDirectory
    模块目录（相对仓库根目录，或仓库根内的绝对路径），默认 modules/<artifactId>。
    该目录必须位于仓库根目录内，最终写入根 pom.xml 的 <module> 使用正斜杠形式。

.PARAMETER Description
    模块描述，写入 pom.xml 的 <description> 与 README.md。

.PARAMETER RegisterModule
    是否把模块注册到根 pom.xml 的 <modules>，默认 true。可使用 -RegisterModule:$false 或 -RegisterModule false 跳过注册。
    说明：Windows PowerShell 5.1 通过 powershell.exe -File 调用时会把该参数当作字符串传入，
    因此脚本兼容 true/false、$true/$false 与 1/0（不区分大小写）。

.PARAMETER FrameworkVersion
    父 POM（com.hpny:project-framework）的版本，默认 3.0.0，必须与根 pom.xml 的版本一致。

.EXAMPLE
    .\scripts\new-module.ps1 -ArtifactId order-service -PackageName com.hpny.orders -Description "订单业务模块"

.EXAMPLE
    .\scripts\new-module.ps1 -ArtifactId order-service -PackageName com.hpny.orders -WhatIf

.EXAMPLE
    .\scripts\new-module.ps1 -ArtifactId order-service -PackageName com.hpny.orders -ModuleDirectory modules/trade/order-service -RegisterModule:$false
#>
[CmdletBinding(SupportsShouldProcess = $true)]
param(
    [Parameter(Mandatory = $true)]
    [string]$ArtifactId,

    [Parameter(Mandatory = $true)]
    [string]$PackageName,

    [string]$ModuleDirectory = "",

    [string]$Description = "",

    [object]$RegisterModule = $true,

    [string]$FrameworkVersion = "3.0.0",

    # 宿主应用启动类所在包；复制仓库并改名后按需覆盖（默认沿用基座骨架 com.hpny.app）
    [string]$HostPackage = "com.hpny.app"
)

$ErrorActionPreference = "Stop"

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$pomNs = "http://maven.apache.org/POM/4.0.0"

function Write-Utf8File {
    param([string]$Path, [string]$Content)
    [System.IO.File]::WriteAllText($Path, $Content, $utf8NoBom)
}

function ConvertTo-XmlText {
    param([string]$Text)
    if ($null -eq $Text) {
        return ""
    }
    return $Text.Replace('&', '&amp;').Replace('<', '&lt;').Replace('>', '&gt;').Replace('"', '&quot;').Replace("'", '&apos;')
}

function Normalize-MavenModulePath {
    param([string]$Path)
    $p = $Path.Trim().Replace('\', '/')
    while ($p.StartsWith('./')) {
        $p = $p.Substring(2)
    }
    while ($p.Contains('//')) {
        $p = $p.Replace('//', '/')
    }
    return $p.TrimEnd('/')
}

function Test-BytesEqual {
    param([byte[]]$Left, [byte[]]$Right)
    if ($Left.Length -ne $Right.Length) {
        return $false
    }
    for ($i = 0; $i -lt $Left.Length; $i++) {
        if ($Left[$i] -ne $Right[$i]) {
            return $false
        }
    }
    return $true
}

# 1. 参数校验：沿用 new-project.ps1 的 artifactId / 包名规则
if ($ArtifactId -cnotmatch '^[a-z][a-z0-9-]*$') {
    throw "ArtifactId 必须以小写字母开头，且只能包含小写字母、数字和连字符，例如 order-service"
}
if ($PackageName -cnotmatch '^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$') {
    throw "PackageName 必须是合法的小写包名，例如 com.hpny.orders"
}
if ($FrameworkVersion -notmatch '^[0-9]+(\.[0-9]+)+([.-][0-9A-Za-z]+)*$') {
    throw "FrameworkVersion 必须是合法的版本号，例如 3.0.0 或 3.0.0-SNAPSHOT"
}
if ([string]::IsNullOrWhiteSpace($Description)) {
    $Description = "基于 project-framework 的业务模块"
}

# RegisterModule 用 object 接收并自行解析：在会话内直接调用时是 bool，powershell.exe -File 调用时会变成字符串
try {
    $registerModuleEnabled = $true
    if ($RegisterModule -is [bool]) {
        $registerModuleEnabled = $RegisterModule
    } elseif ($RegisterModule -is [string]) {
        $rawRegister = $RegisterModule.Trim().TrimStart(':').Trim().ToLowerInvariant()
        if (@('true', '$true', '1') -contains $rawRegister) {
            $registerModuleEnabled = $true
        } elseif (@('false', '$false', '0') -contains $rawRegister) {
            $registerModuleEnabled = $false
        } else {
            throw "只支持 true/false（或 1/0）"
        }
    } elseif (($RegisterModule -is [int]) -or ($RegisterModule -is [long])) {
        if ($RegisterModule -eq 0) {
            $registerModuleEnabled = $false
        } elseif ($RegisterModule -eq 1) {
            $registerModuleEnabled = $true
        } else {
            throw "只支持 true/false（或 1/0）"
        }
    } else {
        throw "只支持 true/false（或 1/0）"
    }
} catch {
    throw "RegisterModule 参数无效：$($_.Exception.Message)。请使用 -RegisterModule true/false（或 -RegisterModule:`$false）"
}

# 2. 定位仓库根目录与模块目录
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$frameworkRoot = [System.IO.Path]::GetFullPath((Split-Path -Parent $scriptDir))
$frameworkRoot = $frameworkRoot.TrimEnd([char[]]@('\', '/'))
$rootPomPath = Join-Path $frameworkRoot "pom.xml"
if (-not [System.IO.File]::Exists($rootPomPath)) {
    throw "找不到仓库根 POM：$rootPomPath"
}

if ([string]::IsNullOrWhiteSpace($ModuleDirectory)) {
    $ModuleDirectory = "modules/$ArtifactId"
}
if ([System.IO.Path]::IsPathRooted($ModuleDirectory)) {
    $target = [System.IO.Path]::GetFullPath($ModuleDirectory)
} else {
    $target = [System.IO.Path]::GetFullPath((Join-Path $frameworkRoot $ModuleDirectory))
}
$target = $target.TrimEnd([char[]]@('\', '/'))

if ($target -ieq $frameworkRoot) {
    throw "ModuleDirectory 不能指向仓库根目录：$target"
}
$rootPrefix = $frameworkRoot + [System.IO.Path]::DirectorySeparatorChar
if (-not $target.StartsWith($rootPrefix, [System.StringComparison]::OrdinalIgnoreCase)) {
    throw "ModuleDirectory 必须位于仓库根目录内：$target（仓库根目录：$frameworkRoot）"
}
$moduleRel = $target.Substring($rootPrefix.Length).Replace('\', '/')
$segments = @($moduleRel -split '/')
$badSegment = @($segments | Where-Object { $_ -eq '' -or $_ -eq '.' -or $_ -eq '..' })
if ($moduleRel -eq '' -or $badSegment.Count -gt 0) {
    throw "ModuleDirectory 不是合法的仓库相对路径：$ModuleDirectory"
}
$depth = $segments.Count
# 例如 modules/order-service（深度 2）→ ../../pom.xml；modules/trade/order-service（深度 3）→ ../../../pom.xml
$parentRelativePath = ((@('../') * $depth) -join '') + 'pom.xml'

$appName = (@($ArtifactId -split '[^A-Za-z0-9]+') |
    Where-Object { $_ } |
    ForEach-Object { $_.Substring(0, 1).ToUpperInvariant() + $_.Substring(1) }) -join ''
$appClass = $appName + "Application"
$packageDir = $PackageName -replace '\.', '/'
$javaRelPath = "src/main/java/$packageDir/$appClass.java"
$ymlRelPath = "src/main/resources/application.yml"

# 3. 读取并校验根 POM（保留原始字节用于回滚）
$rootPomBytes = [System.IO.File]::ReadAllBytes($rootPomPath)
$rootPomHasBom = ($rootPomBytes.Length -ge 3 -and $rootPomBytes[0] -eq 0xEF -and $rootPomBytes[1] -eq 0xBB -and $rootPomBytes[2] -eq 0xBF)
$rootPomText = [System.Text.Encoding]::UTF8.GetString($rootPomBytes)
if ($rootPomHasBom -and $rootPomText.Length -gt 0 -and $rootPomText[0] -eq [char]0xFEFF) {
    $rootPomText = $rootPomText.Substring(1)
}
try {
    [xml]$rootXml = $rootPomText
} catch {
    throw "无法解析根 pom.xml：$($_.Exception.Message)"
}
$rootNs = New-Object System.Xml.XmlNamespaceManager($rootXml.NameTable)
$rootNs.AddNamespace('m', $pomNs)
$rootGroupNode = $rootXml.SelectSingleNode('/m:project/m:groupId', $rootNs)
$rootArtifactNode = $rootXml.SelectSingleNode('/m:project/m:artifactId', $rootNs)
$rootVersionNode = $rootXml.SelectSingleNode('/m:project/m:version', $rootNs)
$rootGroupId = ''
$rootArtifactId = ''
$rootVersion = ''
if ($null -ne $rootGroupNode) { $rootGroupId = $rootGroupNode.InnerText.Trim() }
if ($null -ne $rootArtifactNode) { $rootArtifactId = $rootArtifactNode.InnerText.Trim() }
if ($null -ne $rootVersionNode) { $rootVersion = $rootVersionNode.InnerText.Trim() }
if ([string]::IsNullOrWhiteSpace($rootGroupId) -or [string]::IsNullOrWhiteSpace($rootArtifactId) -or
    [string]::IsNullOrWhiteSpace($rootVersion)) {
    throw "根 pom.xml 缺少 groupId / artifactId / version，无法生成业务模块"
}
# 复制仓库作为项目基座后，根 POM 的 GAV 会被改名（docs/DEVELOPMENT 第 9 节），
# 因此这里以“实际读到的坐标”为准，不再硬编码 com.hpny:project-framework。
if ($rootVersion -ne $FrameworkVersion) {
    Write-Warning "-FrameworkVersion $FrameworkVersion 与根 POM 版本 $rootVersion 不一致，已改用根 POM 版本 $rootVersion 作为父版本，确保父 POM 可解析"
}
$effectiveVersion = $rootVersion

# 3.1 重复 artifactId 检测：同一 artifactId 出现在不同目录会让 Maven 报
#     “Project ... is duplicated in the reactor”，而脚本此前仍会提示成功。
#     因此先扫描已注册模块的 pom.xml，冲突即失败，避免产出坏 reactor。
$duplicateArtifactPath = $null
$modulesRegexForDup = New-Object System.Text.RegularExpressions.Regex('(?s)<modules\b[^>]*>(.*?)</modules>')
$modulesMatchForDup = $modulesRegexForDup.Match($rootPomText)
if ($modulesMatchForDup.Success) {
    foreach ($moduleMatch in [regex]::Matches($modulesMatchForDup.Groups[1].Value, '<module\b[^>]*>(.*?)</module>', [System.Text.RegularExpressions.RegexOptions]::Singleline)) {
        $registeredRel = Normalize-MavenModulePath $moduleMatch.Groups[1].Value
        $registeredPom = Join-Path $frameworkRoot ($registeredRel.Replace('/', [System.IO.Path]::DirectorySeparatorChar))
        $registeredPom = Join-Path $registeredPom 'pom.xml'
        if (-not [System.IO.File]::Exists($registeredPom)) { continue }
        try {
            [xml]$registeredXml = [System.IO.File]::ReadAllText($registeredPom, [System.Text.Encoding]::UTF8)
            $registeredNs = New-Object System.Xml.XmlNamespaceManager($registeredXml.NameTable)
            $registeredNs.AddNamespace('m', $pomNs)
            $registeredArtifact = $registeredXml.SelectSingleNode('/m:project/m:artifactId', $registeredNs)
            if ($null -ne $registeredArtifact -and $registeredArtifact.InnerText.Trim() -eq $ArtifactId -and
                $registeredRel -ine $moduleRel) {
                $duplicateArtifactPath = $registeredRel
                break
            }
        } catch {
            # 模块 POM 解析失败不阻断本流程，交由 Maven 自身报错
        }
    }
}
if ($null -ne $duplicateArtifactPath) {
    throw "artifactId '$ArtifactId' 已被模块 $duplicateArtifactPath 占用；同一 artifactId 重复出现会导致 Maven reactor 报错。请换一个 ArtifactId 或删除重复模块。"
}

# 4. 规划根 POM 的模块注册（只计算新文本，不在此处写入）
$registrationStatus = 'disabled'
$newRootPomText = $rootPomText
$commentArtifact = $ArtifactId.Replace('--', '-')
$moduleComment = "<!-- 业务模块：$commentArtifact（由 scripts/new-module.ps1 生成） -->"
if ($registerModuleEnabled) {
    $modulesRegex = New-Object System.Text.RegularExpressions.Regex('(?s)<modules\b[^>]*>(.*?)</modules>')
    $modulesMatch = $modulesRegex.Match($rootPomText)
    if (-not $modulesMatch.Success) {
        throw "根 pom.xml 中未找到 <modules>...</modules> 区块，无法自动注册模块；请手动注册，或使用 -RegisterModule:`$false 跳过注册。"
    }
    $modulesBlock = $modulesMatch.Groups[1].Value
    $alreadyRegistered = $false
    $moduleMatches = [regex]::Matches($modulesBlock, '<module\b[^>]*>(.*?)</module>', [System.Text.RegularExpressions.RegexOptions]::Singleline)
    foreach ($moduleMatch in $moduleMatches) {
        $existingModule = Normalize-MavenModulePath $moduleMatch.Groups[1].Value
        if ($existingModule -ieq $moduleRel) {
            $alreadyRegistered = $true
            break
        }
    }
    if ($alreadyRegistered) {
        $registrationStatus = 'exists'
    } else {
        $registrationStatus = 'insert'
        # 换行符跟随根 POM 现有风格
        $newline = "`n"
        if ($rootPomText.Contains("`r`n")) {
            $newline = "`r`n"
        }
        # 缩进跟随现有 <module> 行；没有既有模块时在 <modules> 行缩进基础上追加一级
        $moduleIndentMatches = [regex]::Matches($modulesBlock, '(?m)^([ \t]*)<module\b')
        $openLineStart = $rootPomText.LastIndexOf("`n", $modulesMatch.Index) + 1
        $openPrefix = $rootPomText.Substring($openLineStart, $modulesMatch.Index - $openLineStart)
        $openIndent = [regex]::Match($openPrefix, '^[ \t]*').Value
        if ($moduleIndentMatches.Count -gt 0) {
            $moduleIndent = $moduleIndentMatches[$moduleIndentMatches.Count - 1].Groups[1].Value
        } elseif ($openIndent.Contains("`t")) {
            $moduleIndent = $openIndent + "`t"
        } else {
            $moduleIndent = $openIndent + '    '
        }
        $moduleLine = '<module>' + (ConvertTo-XmlText $moduleRel) + '</module>'
        $closeTag = '</modules>'
        $closeIndex = $modulesMatch.Index + $modulesMatch.Length - $closeTag.Length
        $closeLineStart = $rootPomText.LastIndexOf("`n", $closeIndex - 1) + 1
        $beforeClose = $rootPomText.Substring($closeLineStart, $closeIndex - $closeLineStart)
        if ($beforeClose -match '^[ \t]*$') {
            # 常规情况：</modules> 独占一行，在它之前插入“注释 + module”两行
            $insertion = $moduleIndent + $moduleComment + $newline + $moduleIndent + $moduleLine + $newline
            $newRootPomText = $rootPomText.Substring(0, $closeLineStart) + $insertion + $rootPomText.Substring($closeLineStart)
        } else {
            # 兜底：</modules> 与上一个元素在同一行，另起新行插入并让 </modules> 独占一行
            $insertion = $newline + $moduleIndent + $moduleComment + $newline + $moduleIndent + $moduleLine + $newline + $openIndent
            $newRootPomText = $rootPomText.Substring(0, $closeIndex) + $insertion + $rootPomText.Substring($closeIndex)
        }
    }
}

# 5. 检查目标目录：不存在或为空则生成；已存在且是同一模块则跳过文件生成（保证重复执行安全、幂等）
$targetExists = [System.IO.Directory]::Exists($target)
if ([System.IO.File]::Exists($target)) {
    throw "ModuleDirectory 指向已存在的文件而不是目录：$target"
}
$existingMode = $false
if ($targetExists) {
    $entries = @(Get-ChildItem -LiteralPath $target -Force)
    if ($entries.Count -gt 0) {
        $existingPomPath = Join-Path $target 'pom.xml'
        $isSameModule = $false
        if ([System.IO.File]::Exists($existingPomPath)) {
            try {
                [xml]$existingXml = [System.IO.File]::ReadAllText($existingPomPath, [System.Text.Encoding]::UTF8)
                $existingNs = New-Object System.Xml.XmlNamespaceManager($existingXml.NameTable)
                $existingNs.AddNamespace('m', $pomNs)
                $existingArtifactNode = $existingXml.SelectSingleNode('/m:project/m:artifactId', $existingNs)
                $existingParentNode = $existingXml.SelectSingleNode('/m:project/m:parent/m:artifactId', $existingNs)
                if ($null -ne $existingArtifactNode -and $existingArtifactNode.InnerText.Trim() -eq $ArtifactId -and
                    $null -ne $existingParentNode -and $existingParentNode.InnerText.Trim() -eq 'project-framework') {
                    $isSameModule = $true
                }
            } catch {
                $isSameModule = $false
            }
        }
        if (-not $isSameModule) {
            throw "目标目录已存在且非空，且不是已生成的 $ArtifactId 业务模块：$target。请更换目录或清理该目录后重试。"
        }
        $existingMode = $true
    }
}

# 6. 计算待生成文件内容（先生成字符串，再统一写入，便于 -WhatIf 与失败回滚）
$pomTemplate = @'
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>{{FRAMEWORK_GROUP_ID}}</groupId>
        <artifactId>{{FRAMEWORK_ARTIFACT_ID}}</artifactId>
        <version>{{FRAMEWORK_VERSION}}</version>
        <relativePath>{{PARENT_RELATIVE_PATH}}</relativePath>
    </parent>

    <artifactId>{{ARTIFACT_ID}}</artifactId>
    <name>{{ARTIFACT_ID}}</name>
    <description>{{DESCRIPTION}}</description>

    <dependencies>
        <!-- 框架 starter；其 Web / Validation / AOP / Redis 依赖为可选依赖，由业务模块按需显式声明 -->
        <dependency>
            <groupId>{{FRAMEWORK_GROUP_ID}}</groupId>
            <artifactId>framework-spring-boot-starter</artifactId>
        </dependency>
        <!-- 以下 Web、参数校验、AOP 按需保留或删除；需要 Redis 时再添加 spring-boot-starter-data-redis -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-aop</artifactId>
        </dependency>
        <!-- 测试依赖：框架测试夹具与 Spring Boot 测试支持 -->
        <dependency>
            <groupId>{{FRAMEWORK_GROUP_ID}}</groupId>
            <artifactId>framework-test</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <!-- 可执行 jar；若本模块仅作为库被 application 模块依赖，请按 README 改造入口类并跳过 repackage -->
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
'@
$pomContent = $pomTemplate.Replace('{{ARTIFACT_ID}}', $ArtifactId)
$pomContent = $pomContent.Replace('{{DESCRIPTION}}', (ConvertTo-XmlText $Description))
$pomContent = $pomContent.Replace('{{FRAMEWORK_VERSION}}', (ConvertTo-XmlText $effectiveVersion))
$pomContent = $pomContent.Replace('{{FRAMEWORK_GROUP_ID}}', (ConvertTo-XmlText $rootGroupId))
$pomContent = $pomContent.Replace('{{FRAMEWORK_ARTIFACT_ID}}', (ConvertTo-XmlText $rootArtifactId))
$pomContent = $pomContent.Replace('{{PARENT_RELATIVE_PATH}}', (ConvertTo-XmlText $parentRelativePath))

$javaTemplate = @'
package {{PACKAGE_NAME}};

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * {{ARTIFACT_ID}} 业务模块入口（由 scripts/new-module.ps1 生成）。
 *
 * <p>当前可直接独立启动部署；若后续仅作为库模块被 application 模块依赖，请删除本启动类
 * （或移除 @SpringBootApplication 注解与 main 方法），避免宿主组件扫描时出现多个
 * @SpringBootConfiguration，同时避免与宿主应用重复打包。</p>
 */
@SpringBootApplication
public class {{APP_CLASS}} {

    public static void main(String[] args) {
        SpringApplication.run({{APP_CLASS}}.class, args);
    }
}
'@
$javaContent = $javaTemplate.Replace('{{PACKAGE_NAME}}', $PackageName).Replace('{{ARTIFACT_ID}}', $ArtifactId).Replace('{{APP_CLASS}}', $appClass)

$ymlTemplate = @'
# {{ARTIFACT_ID}} 业务模块配置（由 scripts/new-module.ps1 生成）
server:
  # 模块端口；作为库模块被宿主应用依赖时，请删除本文件或合并到宿主配置，避免覆盖宿主端口
  port: 8080

spring:
  application:
    name: {{ARTIFACT_ID}}

# 框架能力默认自动装配；如需启用 JWT，请按框架文档通过环境变量提供 Base64 编码的至少 32 字节随机密钥。
'@
$ymlContent = $ymlTemplate.Replace('{{ARTIFACT_ID}}', $ArtifactId)

$readmeTemplate = @'
# {{ARTIFACT_ID}}

{{DESCRIPTION}}

- 模块目录：`{{MODULE_REL}}`
- 基础包名：`{{PACKAGE_NAME}}`
- 启动类：`{{PACKAGE_NAME}}.{{APP_CLASS}}`
- 父 POM：`{{FRAMEWORK_GROUP_ID}}:{{FRAMEWORK_ARTIFACT_ID}}`（`relativePath` 为 `{{PARENT_RELATIVE_PATH}}`，已按模块目录相对仓库根的深度计算）

本模块由仓库根目录的 `scripts/new-module.ps1` 生成，包含可独立启动的 Spring Boot 入口类；在 `-RegisterModule` 为 `true`（默认）时会自动尝试注册到根 `pom.xml` 的 `<modules>`，已存在同名 `<module>` 时跳过（幂等）。

## 目录结构

```text
{{MODULE_REL}}/
├── pom.xml
├── README.md
└── src/main
    ├── java/.../{{APP_CLASS}}.java   # 业务模块入口（可独立启动，也可改造为库模块）
    └── resources/application.yml     # 端口与应用名
```

## 在根 POM 中注册

脚本默认会自动注册；若生成时使用了 `-RegisterModule:$false`，或需要手动补注册，请在仓库根 `pom.xml` 的 `<modules>` 内、`</modules>` 之前添加：

```xml
        <!-- 业务模块：{{ARTIFACT_ID}}（由 scripts/new-module.ps1 生成） -->
        <module>{{MODULE_REL}}</module>
```

注册后，从仓库根目录执行（非 Windows 环境将 `.\mvnw.cmd` 换成 `./mvnw`）：

```powershell
# 运行本模块测试（-am 会一并构建依赖的框架模块）
.\mvnw.cmd -pl {{MODULE_REL}} -am test

# 首次直接启动本模块前，需要先在仓库根安装全部模块（含框架模块）
.\mvnw.cmd install -DskipTests

# 启动本模块
.\mvnw.cmd -pl {{MODULE_REL}} spring-boot:run
```

> 生成的 `pom.xml` 继承根 POM 的依赖管理，`framework-spring-boot-starter` 与 `framework-test` 无需重复声明版本；移动本模块目录后请同步调整 `<relativePath>`（每多一级目录增加一个 `../`）。

## 如何被 application 模块依赖

1. 在宿主应用模块（例如 `examples/demo-app` 或独立聚合模块）的 `pom.xml` 中加入依赖：

```xml
        <dependency>
            <groupId>{{FRAMEWORK_GROUP_ID}}</groupId>
            <artifactId>{{ARTIFACT_ID}}</artifactId>
            <version>${project.version}</version>
        </dependency>
```

2. 宿主应用的 `@SpringBootApplication` 默认只扫描自身所在包及子包。若 `{{PACKAGE_NAME}}` 不在宿主启动类的包路径下，请显式扩展扫描范围，例如：

```java
@SpringBootApplication(scanBasePackages = {"{{HOST_PACKAGE}}", "{{PACKAGE_NAME}}"})
```

3. **作为库模块使用时，请完成以下改造**，避免与宿主应用冲突：
   - 删除 `{{APP_CLASS}}.java`（或去掉 `@SpringBootApplication` 与 `main` 方法）。否则宿主组件扫描到它时会出现多个 `@SpringBootConfiguration`，Spring Boot 测试可能失败。
   - 删除或重命名 `src/main/resources/application.yml`（或将配置合并到宿主的 `application.yml`），避免与宿主的端口、应用名等配置冲突。
   - 在 `pom.xml` 的 `spring-boot-maven-plugin` 中增加 `<configuration><skip>true</skip></configuration>`，跳过可执行 jar 的 repackage，由宿主应用完成打包。

## 依赖裁剪

- `framework-spring-boot-starter` 的 Web / Validation / AOP / Redis 依赖为可选依赖，生成的 `pom.xml` 默认显式声明了 `spring-boot-starter-web`、`spring-boot-starter-validation`、`spring-boot-starter-aop`；不需要的请删除，需要 Redis 时再添加 `spring-boot-starter-data-redis`。
- 测试依赖默认包含 `framework-test` 与 `spring-boot-starter-test`，均为 `test` 作用域。

## 配置说明

- `src/main/resources/application.yml` 中 `server.port` 默认为 `8080`，多个模块同时启动时请修改端口；`spring.application.name` 已设置为 `{{ARTIFACT_ID}}`。
- 框架的 Web / 日志 / 校验等自动装配默认生效；启用 JWT 前请按框架文档通过环境变量提供 Base64 编码的至少 32 字节随机密钥。
'@
# 宿主应用包名默认沿用基座骨架的 com.hpny.app；复制改名后可用 -HostPackage 覆盖
$hostPackage = $HostPackage
$readmeContent = $readmeTemplate.Replace('{{ARTIFACT_ID}}', $ArtifactId).Replace('{{MODULE_REL}}', $moduleRel).Replace('{{PACKAGE_NAME}}', $PackageName).Replace('{{APP_CLASS}}', $appClass).Replace('{{DESCRIPTION}}', $Description).Replace('{{PARENT_RELATIVE_PATH}}', $parentRelativePath).Replace('{{FRAMEWORK_GROUP_ID}}', (ConvertTo-XmlText $rootGroupId)).Replace('{{FRAMEWORK_ARTIFACT_ID}}', (ConvertTo-XmlText $rootArtifactId)).Replace('{{FRAMEWORK_VERSION}}', (ConvertTo-XmlText $effectiveVersion)).Replace('{{HOST_PACKAGE}}', $hostPackage)

$plannedFiles = @()
if (-not $existingMode) {
    $plannedFiles = @('pom.xml', $javaRelPath, $ymlRelPath, 'README.md')
}

# 7. -WhatIf：只打印计划，不执行任何写入
if ($WhatIfPreference) {
    Write-Host "[WhatIf] 仅演示，不会写入任何文件，也不会修改根 pom.xml。"
    Write-Host "模块目录：$target（Maven 模块路径：$moduleRel）"
    if ($existingMode) {
        Write-Host "  - 模块目录已存在且匹配 $ArtifactId，将跳过文件生成（不覆盖已有内容）。"
    } elseif ($targetExists) {
        Write-Host "  - 目标目录已存在且为空，将写入："
        foreach ($rel in $plannedFiles) { Write-Host "      $moduleRel/$rel" }
    } else {
        Write-Host "  - 将创建目录并写入："
        foreach ($rel in $plannedFiles) { Write-Host "      $moduleRel/$rel" }
    }
    if ($registrationStatus -eq 'disabled') {
        Write-Host "  - 不修改根 pom.xml（-RegisterModule=false）。"
    } elseif ($registrationStatus -eq 'exists') {
        Write-Host "  - 根 pom.xml 已注册模块 $moduleRel，将跳过（幂等）。"
    } else {
        Write-Host "  - 在根 pom.xml 的 </modules> 前插入：$moduleComment"
        Write-Host "      <module>$moduleRel</module>"
    }
    Write-Host "下一步（实际执行时）：." + "\mvnw.cmd -pl $moduleRel -am test"
    return
}

# 8. 事务式写入：任一环节失败则回滚模块目录与根 POM，并抛出错误
$createdTarget = $false
$wroteModuleFiles = $false
$rootPomWriteAttempted = $false
$tempPomPath = $null
$fileContents = @{
    'pom.xml' = $pomContent
    $javaRelPath = $javaContent
    $ymlRelPath = $ymlContent
    'README.md' = $readmeContent
}
try {
    if (-not $existingMode) {
        if (-not $targetExists) {
            [void][System.IO.Directory]::CreateDirectory($target)
            $createdTarget = $true
        }
        foreach ($rel in $plannedFiles) {
            $fullPath = Join-Path $target ($rel.Replace('/', '\'))
            $parentDir = Split-Path -Parent $fullPath
            if (-not [System.IO.Directory]::Exists($parentDir)) {
                [void][System.IO.Directory]::CreateDirectory($parentDir)
            }
            Write-Utf8File -Path $fullPath -Content $fileContents[$rel]
        }
        $wroteModuleFiles = $true
    }
    if ($registrationStatus -eq 'insert') {
        $rootPomWriteAttempted = $true
        $pomEncoding = New-Object System.Text.UTF8Encoding($rootPomHasBom)
# 临时文件写到系统临时目录：放仓库根会在进程被强杀/Ctrl+C 时留下陌生文件污染 git 工作区
$tempPomPath = Join-Path ([System.IO.Path]::GetTempPath()) ("new-module-pom-" + [Guid]::NewGuid().ToString('N') + ".tmp")
        [System.IO.File]::WriteAllText($tempPomPath, $newRootPomText, $pomEncoding)
        try {
            # 优先原子替换，避免写一半留下不完整的 POM
            [System.IO.File]::Replace($tempPomPath, $rootPomPath, $null)
            $tempPomPath = $null
        } catch {
            Move-Item -LiteralPath $tempPomPath -Destination $rootPomPath -Force
            $tempPomPath = $null
        }
    }
} catch {
    $failure = $_
    $rollbackErrors = @()
    if ($null -ne $tempPomPath -and [System.IO.File]::Exists($tempPomPath)) {
        try {
            [System.IO.File]::Delete($tempPomPath)
        } catch {
            $rollbackErrors += "删除根目录临时文件失败：$($_.Exception.Message)"
        }
    }
    if ($rootPomWriteAttempted) {
        try {
            $currentBytes = [System.IO.File]::ReadAllBytes($rootPomPath)
            if (-not (Test-BytesEqual -Left $currentBytes -Right $rootPomBytes)) {
                [System.IO.File]::WriteAllBytes($rootPomPath, $rootPomBytes)
            }
        } catch {
            $rollbackErrors += "恢复根 pom.xml 失败：$($_.Exception.Message)"
        }
    }
    try {
        if ($createdTarget) {
            if ([System.IO.Directory]::Exists($target)) {
                Remove-Item -LiteralPath $target -Recurse -Force
            }
        } elseif ($targetExists -and [System.IO.Directory]::Exists($target)) {
            # 目标目录原本为空，只清理本次生成的子项，保留该空目录
            Get-ChildItem -LiteralPath $target -Force -ErrorAction SilentlyContinue | ForEach-Object {
                Remove-Item -LiteralPath $_.FullName -Recurse -Force
            }
        }
    } catch {
        $rollbackErrors += "清理模块目录失败：$($_.Exception.Message)"
    }
    $message = "生成业务模块失败：$($failure.Exception.Message)"
    if ($rollbackErrors.Count -gt 0) {
        $message += "；回滚过程中出现异常：" + ($rollbackErrors -join '；')
    } else {
        $message += "。已回滚本次生成的文件与根 pom.xml 修改。"
    }
    throw $message
}

# 9. 成功输出
if ($existingMode) {
    Write-Host "模块目录已存在且匹配 $ArtifactId，跳过文件生成（不覆盖已有内容）：$target"
} else {
    Write-Host "已生成业务模块：$moduleRel（$target）"
    foreach ($rel in $plannedFiles) { Write-Host "  $moduleRel/$rel" }
}
if ($registrationStatus -eq 'insert') {
    Write-Host "已注册到根 pom.xml 的 <modules>：$moduleRel"
} elseif ($registrationStatus -eq 'exists') {
    Write-Host "根 pom.xml 中已存在模块 $moduleRel，跳过注册（幂等）。"
} else {
    Write-Host "未修改根 pom.xml（-RegisterModule=false），请按 $moduleRel/README.md 手动注册。"
}
Write-Host "下一步："
Write-Host "  1. 按需调整端口与应用名：$moduleRel/$ymlRelPath"
Write-Host "  2. 运行测试（仓库根目录）：.\mvnw.cmd -pl $moduleRel -am test"
Write-Host "  3. 首次启动前先安装框架模块：.\mvnw.cmd install -DskipTests"
Write-Host "  4. 启动模块：.\mvnw.cmd -pl $moduleRel spring-boot:run"
Write-Host "  5. 查看依赖方式与库模块改造说明：$moduleRel/README.md"
