<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/folders/init-folder.json ($initFolder, a URL) into init-folder.xml, which the
  plugin reads at runtime (Archi Toolbox > Init folder on folders):

    <structure name="Init folder">
       <folder name="Context"/>
       <folder name="Business support"/>
    </structure>

  The JSON file is one structure: an object with its "folders", written as in
  folder-structures.json (a name, or { "name": ..., "folders": [...] }):
    { "folders": ["Context", "Business support", { "name": "Archive", "folders": ["2025"] }] }

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      xmlns:f="urn:local"
      xmlns:err="http://www.w3.org/2005/xqt-errors"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:param name="initFolder" as="xs:string" required="yes"/>

   <!-- f:name and f:folders: the folders, checked and written as <folder name> -->
   <xsl:include href="folders-common.xsl"/>

   <xsl:template match="/">
      <xsl:variable name="config" as="item()?">
         <xsl:try select="cfg:json($initFolder)">
            <xsl:catch>
               <xsl:call-template name="config-error"><xsl:with-param name="text">init-folder.json: the file is not valid JSON: <xsl:value-of select="$err:description"/></xsl:with-param></xsl:call-template>
            </xsl:catch>
         </xsl:try>
      </xsl:variable>
      <xsl:if test="not($config instance of map(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">init-folder.json: the file must be one structure: { "folders": [ ... ] }.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:for-each select="map:keys($config)[not(. = 'folders')]">
         <xsl:call-template name="config-error"><xsl:with-param name="text">init-folder.json: unknown field "<xsl:value-of select="."/>" (the structure has "folders").</xsl:with-param></xsl:call-template>
      </xsl:for-each>
      <xsl:if test="not($config?folders instance of array(*)) or array:size($config?folders) = 0">
         <xsl:call-template name="config-error"><xsl:with-param name="text">init-folder.json: "folders" must be a non-empty array of folder names or { "name": ..., "folders": [...] } objects.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <structure name="Init folder">
         <xsl:sequence select="f:folders($config?folders, 'init-folder.json')"/>
      </structure>
   </xsl:template>
</xsl:stylesheet>
