<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/connectors/pattern-requests.json ($config, a URL) into pattern-requests.xml,
  which the plugin reads at runtime (Request new pattern / technology stack, Submit pattern
  request, Ongoing requests) and Sync patterns, which use the same git repository:

    <patternRequests repository="https://github.com/my-org/patterns.git" baseBranch="main"
          branchPrefix="pattern-request/" folder="pattern-requests"
          releaseBranch="release" releaseFolder="plugin-patterns" checkAtStartup="true"/>

  The JSON file:
    {
      "repository": "https://github.com/my-org/patterns.git",
      "baseBranch": "main",
      "branchPrefix": "pattern-request/",
      "folder": "pattern-requests",
      "releaseBranch": "release",
      "releaseFolder": "plugin-patterns",
      "checkAtStartup": true
    }

  "repository": the https:// address of the git repository the requests are pushed to (empty:
  requests can be drawn but not submitted). "baseBranch" (default: the repository's default
  branch): the branch each request branch starts from. "branchPrefix" (default
  "pattern-request/"): the start of each request branch's name, also how Ongoing requests finds
  them. "folder" (default "pattern-requests"): where in the repository each request's files go.
  "releaseBranch" (default "release"): the branch Sync patterns downloads the patterns from.
  "releaseFolder" (default "plugin-patterns"): the folder of that branch holding what the build
  writes into target/patterns-release (patterns.xml, patterns.archimate, rules.json,
  release.json). "checkAtStartup" (default true): whether Archi looks for newer patterns, in the
  background, each time it starts.

  Archi only reads the base and release branches and only pushes new branches starting with
  branchPrefix, so the base and release branches can be protected on the git server; neither
  may start with branchPrefix (Ongoing requests would list it as a request).

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:param name="config" as="xs:string" required="yes"/>

   <xsl:template match="/">
      <xsl:variable name="json" select="if (unparsed-text-available($config)) then cfg:json($config) else map { }"/>
      <xsl:if test="not($json instance of map(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: the file must contain a JSON object, e.g. { "repository": "https://github.com/my-org/patterns.git" }.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:for-each select="map:keys($json)[not(. = ('repository', 'baseBranch', 'branchPrefix', 'folder', 'releaseBranch', 'releaseFolder', 'checkAtStartup'))]">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: "<xsl:value-of select="."/>" is not a setting. Use repository, baseBranch, branchPrefix, folder, releaseBranch, releaseFolder and checkAtStartup.</xsl:with-param></xsl:call-template>
      </xsl:for-each>
      <xsl:for-each select="map:keys($json)[. != 'checkAtStartup']">
         <xsl:if test="not($json(.) instance of xs:string)">
            <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: "<xsl:value-of select="."/>" must be text.</xsl:with-param></xsl:call-template>
         </xsl:if>
      </xsl:for-each>
      <xsl:if test="map:contains($json, 'checkAtStartup') and not($json?checkAtStartup instance of xs:boolean)">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: "checkAtStartup" must be true or false.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="repository" select="normalize-space(string($json?repository))"/>
      <xsl:variable name="prefix" select="if (map:contains($json, 'branchPrefix')) then normalize-space($json?branchPrefix) else 'pattern-request/'"/>
      <xsl:variable name="folder" select="replace(if (map:contains($json, 'folder')) then normalize-space($json?folder) else 'pattern-requests', '^/+|/+$', '')"/>
      <xsl:variable name="base" select="normalize-space(string($json?baseBranch))"/>
      <xsl:variable name="release" select="if (map:contains($json, 'releaseBranch') and normalize-space($json?releaseBranch) != '') then normalize-space($json?releaseBranch) else 'release'"/>
      <xsl:variable name="releaseFolder" select="replace(if (map:contains($json, 'releaseFolder')) then normalize-space($json?releaseFolder) else 'plugin-patterns', '^/+|/+$', '')"/>
      <xsl:if test="$repository != '' and not(matches($repository, '^https?://[^/\s]+/\S+$'))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: "repository" must be the https:// address of the git repository (the one for cloning over HTTPS); it is "<xsl:value-of select="$repository"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="$prefix = '' or matches($prefix, '[\s~^:?*\[\\]|\.\.|^/|//')">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: "branchPrefix" must start a valid branch name (no spaces, ~ ^ : ? * [ \ or ..), e.g. "pattern-request/"; it is "<xsl:value-of select="$prefix"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="matches($folder, '\.\.|\\')">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: "folder" must be a folder of the repository, e.g. "pattern-requests"; it is "<xsl:value-of select="$folder"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="matches($release, '[\s~^:?*\[\\]|\.\.|^/|//|/$')">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: "releaseBranch" must be a valid branch name (no spaces, ~ ^ : ? * [ \ or ..), e.g. "release"; it is "<xsl:value-of select="$release"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="matches($releaseFolder, '\.\.|\\')">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: "releaseFolder" must be a folder of the repository, e.g. "plugin-patterns"; it is "<xsl:value-of select="$releaseFolder"/>".</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:for-each select="($base, $release)[. != '' and $prefix != '' and starts-with(., $prefix)]">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/pattern-requests.json: the branch "<xsl:value-of select="."/>" starts with "branchPrefix" ("<xsl:value-of select="$prefix"/>"): request branches must not look like the base or release branch. Change one of them.</xsl:with-param></xsl:call-template>
      </xsl:for-each>
      <xsl:if test="$repository = ''">
         <xsl:call-template name="config-note"><xsl:with-param name="text">connectors/pattern-requests.json has no "repository": pattern requests can be drawn but not submitted, and Sync patterns keeps the patterns the plugin is built with.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <patternRequests repository="{$repository}" baseBranch="{$base}"
            branchPrefix="{$prefix}" folder="{$folder}" releaseBranch="{$release}" releaseFolder="{$releaseFolder}"
            checkAtStartup="{if (map:contains($json, 'checkAtStartup')) then string($json?checkAtStartup) else 'true'}"/>
   </xsl:template>
</xsl:stylesheet>
