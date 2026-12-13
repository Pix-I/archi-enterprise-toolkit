<?xml version="1.0" encoding="UTF-8"?>
<!--
  Folders, as written in folder-structures.json and init-folder.json: a folder is its name
  (text), or an object with a "name" and optional "folders" inside it. f:folders checks
  them (no empty names, no unknown fields, no two folders with the same name next to each
  other, case ignored) and writes them as nested <folder name="..."/>.

  Included by folder-structures.xsl and init-folder.xsl.
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      xmlns:f="urn:local"
      exclude-result-prefixes="#all">

   <!-- A folder's name: text, or the "name" of an object -->
   <xsl:function name="f:name" as="xs:string">
      <xsl:param name="folder"/>
      <xsl:sequence select="normalize-space(string(if ($folder instance of map(*)) then ($folder?name, '')[1] else $folder))"/>
   </xsl:function>

   <xsl:function name="f:folders" as="element()*">
      <xsl:param name="folders"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:if test="exists($folders) and not($folders instance of array(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: "folders" must be an array of folder names or { "name": ..., "folders": [...] } objects.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="names" select="for $folder in $folders?* return lower-case(f:name($folder))"/>
      <xsl:for-each select="$folders?*">
         <xsl:variable name="folder" select="."/>
         <xsl:if test="not($folder instance of xs:string or ($folder instance of map(*) and $folder?name instance of xs:string))">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: folder <xsl:value-of select="position()"/> must be a name (text) or an object with a "name" (text) and optional "folders".</xsl:with-param></xsl:call-template>
         </xsl:if>
         <xsl:variable name="name" select="f:name($folder)"/>
         <xsl:if test="$name = ''">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: folder <xsl:value-of select="position()"/> has an empty name.</xsl:with-param></xsl:call-template>
         </xsl:if>
         <xsl:if test="$folder instance of map(*)">
            <xsl:for-each select="map:keys($folder)[not(. = ('name', 'folders'))]">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> / <xsl:value-of select="$name"/>: unknown field "<xsl:value-of select="."/>" (a folder has "name" and "folders").</xsl:with-param></xsl:call-template>
            </xsl:for-each>
         </xsl:if>
         <xsl:if test="count($names[. = lower-case($name)]) gt 1">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: two folders are named "<xsl:value-of select="$name"/>" (case ignored).</xsl:with-param></xsl:call-template>
         </xsl:if>
         <folder name="{$name}">
            <xsl:if test="$folder instance of map(*)">
               <xsl:sequence select="f:folders($folder?folders, $where || ' / ' || $name)"/>
            </xsl:if>
         </folder>
      </xsl:for-each>
   </xsl:function>
</xsl:stylesheet>
