<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/folders/folder-structures.json ($structures, a URL) into folder-structures.xml,
  which the plugin reads at runtime (Archi Toolbox > Init folder structure on folders):

    <structures>
       <structure name="Project">
          <folder name="As-is">
             <folder name="Applications"/>
          </folder>
          <folder name="Archive"/>
       </structure>
    </structures>

  The JSON file is an array of structures, each with a "name" (shown in the menu) and
  "folders". A folder is its name (text), or an object with a "name" and optional
  "folders" inside it:
    [ { "name": "Project", "folders": [ { "name": "As-is", "folders": ["Applications"] }, "Archive" ] } ]

  Structure names must be unique, and so must folder names next to each other (case ignored).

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

   <xsl:param name="structures" as="xs:string" required="yes"/>

   <!-- f:name and f:folders: the folders, checked and written as <folder name> -->
   <xsl:include href="folders-common.xsl"/>

   <xsl:template match="/">
      <xsl:variable name="config" as="item()?">
         <xsl:try select="cfg:json($structures)">
            <xsl:catch>
               <xsl:call-template name="config-error"><xsl:with-param name="text">folder-structures.json: the file is not valid JSON: <xsl:value-of select="$err:description"/></xsl:with-param></xsl:call-template>
            </xsl:catch>
         </xsl:try>
      </xsl:variable>
      <xsl:if test="not($config instance of array(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">folder-structures.json: the file must be an array of structures: [ { "name": ..., "folders": [ ... ] } ].</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="names" select="for $s in $config?* return if ($s instance of map(*)) then lower-case(normalize-space(string($s?name))) else ''"/>
      <structures>
         <xsl:for-each select="$config?*">
            <xsl:variable name="where" select="'folder-structures.json: structure ' || position()"/>
            <xsl:if test="not(. instance of map(*)) or not(.?name instance of xs:string) or normalize-space(.?name) = ''">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> must be an object with a "name" (text, shown in the menu) and "folders".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="name" select="normalize-space(.?name)"/>
            <xsl:if test="count($names[. = lower-case($name)]) gt 1">
               <xsl:call-template name="config-error"><xsl:with-param name="text">folder-structures.json: two structures are named "<xsl:value-of select="$name"/>" (case ignored).</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="not(.?folders instance of array(*)) or array:size(.?folders) = 0">
               <xsl:call-template name="config-error"><xsl:with-param name="text">folder-structures.json: "<xsl:value-of select="$name"/>" needs a non-empty "folders" array.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <structure name="{$name}">
               <xsl:sequence select="f:folders(.?folders, 'folder-structures.json: &quot;' || $name || '&quot;')"/>
            </structure>
         </xsl:for-each>
      </structures>
   </xsl:template>
</xsl:stylesheet>
