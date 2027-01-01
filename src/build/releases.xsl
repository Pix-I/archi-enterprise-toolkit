<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/connectors/releases.json ($config, a URL) into releases.xml, which the plugin
  reads at runtime (Preferences > Release, Auto-update plugin and the check when Archi starts):

    <releases>
      <release name="alpha" type="local" path="/Users/me/archi-enterprise-toolkit/target"/>
      <release name="beta" type="git" path="https://github.com/my-org/releases.git" branch="release" folder="plugin"/>
    </releases>

  The JSON file (a list; one object alone is a list of one):
    [
      { "release": "alpha", "type": "local", "path": "/Users/me/archi-enterprise-toolkit/target" },
      { "release": "beta", "type": "git", "path": "https://github.com/my-org/releases.git",
        "branch": "release", "folder": "plugin" }
    ]

  "release": its name, shown in Preferences. "type": local or git. "path": for local, the folder
  holding the builds (com.pixlabs.archi.enterprisetoolkit_X.Y.Z.zip); for git, the https:// address
  of the repository holding them. For git only: "branch" (default: the repository's default
  branch) and "folder", the folder of that branch they are in (default: its root). A release with
  an empty "path" is not set up: it is left out.

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:param name="config" as="xs:string" required="yes"/>

   <xsl:template match="/">
      <xsl:variable name="json" select="if (unparsed-text-available($config)) then cfg:json($config) else [ ]"/>
      <xsl:variable name="entries" select="if ($json instance of array(*)) then array:flatten($json) else $json"/>
      <xsl:if test="exists($entries[not(. instance of map(*))])">
         <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/releases.json: the file must be a list of releases, e.g. [ { "release": "alpha", "type": "local", "path": "/folder/of/the/builds" } ].</xsl:with-param></xsl:call-template>
      </xsl:if>
      <releases>
         <xsl:for-each select="$entries">
            <xsl:variable name="entry" select="."/>
            <xsl:variable name="position" select="position()"/>
            <xsl:for-each select="map:keys($entry)">
               <xsl:if test="not(. = ('release', 'type', 'path', 'branch', 'folder'))">
                  <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/releases.json, release <xsl:value-of select="$position"/>: "<xsl:value-of select="."/>" is not a setting. Use release, type, path, branch and folder.</xsl:with-param></xsl:call-template>
               </xsl:if>
               <xsl:if test="not($entry(.) instance of xs:string)">
                  <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/releases.json, release <xsl:value-of select="$position"/>: "<xsl:value-of select="."/>" must be text.</xsl:with-param></xsl:call-template>
               </xsl:if>
            </xsl:for-each>
            <xsl:variable name="name" select="normalize-space(string($entry?release))"/>
            <xsl:variable name="type" select="normalize-space(string($entry?type))"/>
            <xsl:variable name="path" select="replace(string($entry?path), '^\s+|\s+$', '')"/>
            <xsl:variable name="branch" select="normalize-space(string($entry?branch))"/>
            <xsl:variable name="folder" select="replace(normalize-space(string($entry?folder)), '^/+|/+$', '')"/>
            <xsl:if test="$name = ''">
               <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/releases.json, release <xsl:value-of select="$position"/>: "release" must give its name, e.g. "alpha".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="exists($entries[position() lt $position][normalize-space(string(?release)) = $name])">
               <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/releases.json: two releases are named "<xsl:value-of select="$name"/>". Give each its own name.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="not($type = ('local', 'git'))">
               <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/releases.json, "<xsl:value-of select="$name"/>": "type" must be "local" or "git"; it is "<xsl:value-of select="$type"/>".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="$type = 'local' and ($branch || $folder) != ''">
               <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/releases.json, "<xsl:value-of select="$name"/>": "branch" and "folder" are for the git type; for a local release, "path" is the folder of the builds.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <!-- https only: what is downloaded is run by Archi -->
            <xsl:if test="$type = 'git' and $path != '' and not(matches($path, '^https://[^/\s]+/\S+$'))">
               <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/releases.json, "<xsl:value-of select="$name"/>": "path" must be the https:// address of the git repository (the one for cloning over HTTPS); it is "<xsl:value-of select="$path"/>".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="$branch != '' and matches($branch, '[\s~^:?*\[\\]|\.\.|^/|//|/$')">
               <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/releases.json, "<xsl:value-of select="$name"/>": "branch" must be a valid branch name; it is "<xsl:value-of select="$branch"/>".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="matches($folder, '\.\.|\\')">
               <xsl:call-template name="config-error"><xsl:with-param name="text">connectors/releases.json, "<xsl:value-of select="$name"/>": "folder" must be a folder of the repository, e.g. "plugin"; it is "<xsl:value-of select="$folder"/>".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:choose>
               <xsl:when test="$path = ''">
                  <xsl:call-template name="config-note"><xsl:with-param name="text">connectors/releases.json: "<xsl:value-of select="$name"/>" has no "path": it is not shown in Preferences > Release.</xsl:with-param></xsl:call-template>
               </xsl:when>
               <xsl:otherwise>
                  <release name="{$name}" type="{$type}" path="{$path}" branch="{$branch}" folder="{$folder}"/>
               </xsl:otherwise>
            </xsl:choose>
         </xsl:for-each>
      </releases>
   </xsl:template>
</xsl:stylesheet>
