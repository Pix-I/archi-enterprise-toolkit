<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/properties/defaultProperties.json ($defaults, a URL) into
  default-properties.xml, which the plugin reads at runtime:

    <defaultProperties>
       <element type="ApplicationComponent">
          <property name="Status" value="New"/>
       </element>
    </defaultProperties>

  The JSON file is an array of entries:
    [ { "elementType": "$ApplicationElements$", "propertyName": "Status", "defaultValue": "New" } ]

  elementType is an Archi element name (e.g. ApplicationComponent) or a group
  (e.g. $ApplicationElements$; the $ signs are optional). When a group entry and
  a single-type entry set the same property, the single-type entry wins.

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:param name="defaults" as="xs:string" required="yes"/>

   <!-- Grouping and Junction can carry properties too -->
   <xsl:variable name="types" select="($allElements, 'Grouping', 'Junction')"/>

   <xsl:template match="/">
      <xsl:variable name="config" select="cfg:json($defaults)"/>
      <xsl:if test="not($config instance of array(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">defaultProperties.json: the file must contain a JSON array of entries.</xsl:with-param></xsl:call-template>
      </xsl:if>

      <!-- One map per (element type, property) pair, in config order -->
      <xsl:variable name="rules" as="map(*)*">
         <xsl:for-each select="$config?*">
            <xsl:variable name="i" select="position()"/>
            <xsl:if test="not(. instance of map(*))
                          or not(.?elementType instance of xs:string)
                          or not(.?propertyName instance of xs:string)
                          or normalize-space(.?propertyName) = ''
                          or not(.?defaultValue instance of xs:string)">
               <xsl:call-template name="config-error"><xsl:with-param name="text">defaultProperties.json: entry <xsl:value-of select="$i"/> needs "elementType", "propertyName" and "defaultValue" (all text).</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="type" select="normalize-space(.?elementType)"/>
            <xsl:variable name="group" select="if (starts-with($type, '$')) then $type else '$' || $type || '$'"/>
            <xsl:variable name="property" select="normalize-space(.?propertyName)"/>
            <xsl:variable name="value" select=".?defaultValue"/>
            <xsl:choose>
               <xsl:when test="$type = $types">
                  <xsl:sequence select="map { 'type': $type, 'property': $property, 'value': $value, 'single': true(), 'entry': $i }"/>
               </xsl:when>
               <xsl:when test="map:contains($groups, $group)">
                  <xsl:for-each select="$groups($group)">
                     <xsl:sequence select="map { 'type': ., 'property': $property, 'value': $value, 'single': false(), 'entry': $i }"/>
                  </xsl:for-each>
               </xsl:when>
               <xsl:otherwise>
                  <xsl:call-template name="config-error"><xsl:with-param name="text">defaultProperties.json: entry <xsl:value-of select="$i"/> has unknown elementType "<xsl:value-of select="$type"/>". Use an Archi element name such as ApplicationComponent, or one of: <xsl:value-of select="sort(map:keys($groups))" separator=", "/>.</xsl:with-param></xsl:call-template>
               </xsl:otherwise>
            </xsl:choose>
         </xsl:for-each>
      </xsl:variable>

      <defaultProperties>
         <xsl:for-each select="$types">
            <xsl:variable name="type" select="."/>
            <xsl:variable name="forType" select="$rules[?type = $type]"/>
            <xsl:if test="exists($forType)">
               <element type="{$type}">
                  <xsl:for-each select="distinct-values($forType ! ?property)">
                     <xsl:variable name="property" select="."/>
                     <xsl:variable name="candidates" select="$forType[?property = $property]"/>
                     <!-- A single-type entry beats a group entry -->
                     <xsl:variable name="winners" select="if (exists($candidates[?single])) then $candidates[?single] else $candidates"/>
                     <xsl:if test="count(distinct-values($winners ! ?value)) gt 1">
                        <xsl:call-template name="config-error"><xsl:with-param name="text">defaultProperties.json: entries <xsl:value-of select="$winners ! ?entry" separator=" and "/> give "<xsl:value-of select="$type"/>" different values for "<xsl:value-of select="$property"/>".</xsl:with-param></xsl:call-template>
                     </xsl:if>
                     <property name="{$property}" value="{$winners[1]?value}"/>
                  </xsl:for-each>
               </element>
            </xsl:if>
         </xsl:for-each>
      </defaultProperties>
   </xsl:template>
</xsl:stylesheet>
