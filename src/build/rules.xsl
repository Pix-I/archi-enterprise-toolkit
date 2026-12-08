<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/rules.json ($rules, a URL) into rules.xml, which the plugin
  reads at runtime:

    <rules>
       <viewpoint id="enterprise_technical_architecture_diagram" name="Enterprise - Technical Architecture Diagram">
          <rule number="1" sourceTypes="ApplicationComponent" relationship="ServingRelationship"
                targetTypes="ApplicationComponent" allowed="yes" reason="...">
             <source key="Vital" value="global"/>
             <target key="Status" value="New"/>
          </rule>
       </viewpoint>
    </rules>

  The JSON file is an array of viewpoints:
    [
      {
        "viewpointName": "Enterprise - Technical Architecture Diagram",
        "rules": [
          {
            "elementType": "application-component",
            "elementProperties": [ { "key": "Vital", "value": "global" } ],
            "connectionType": "serving-relationship",
            "allowed": "yes" | "no" | "exception",
            "targetElementType": "application-component",
            "targetProperties": [],
            "reason": "..."
          }
        ]
      }
    ]

  viewpointName is the name shown in Archi: one of Archi's viewpoints (the input
  document, Archi's viewpoints.xml) or prefix + name from enterprise-viewpoints.json
  ($viewpoints, a URL). Element types take Archi names in PascalCase or kebab-case,
  or groups such as $ApplicationElements$. connectionType takes a relationship name:
  serving, serving-relationship or ServingRelationship. elementProperties,
  targetProperties and reason are optional.

  XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      xmlns:f="urn:local"
      exclude-result-prefixes="#all">
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:param name="rules" as="xs:string" required="yes"/>
   <xsl:param name="viewpoints" as="xs:string" required="yes"/>

   <xsl:variable name="types" select="($allElements, 'Grouping', 'Junction')"/>
   <xsl:variable name="relationships" select="('AccessRelationship', 'AggregationRelationship', 'AssignmentRelationship',
         'AssociationRelationship', 'CompositionRelationship', 'FlowRelationship', 'InfluenceRelationship',
         'RealizationRelationship', 'ServingRelationship', 'SpecializationRelationship', 'TriggeringRelationship')"/>

   <!-- application-component -> ApplicationComponent -->
   <xsl:function name="f:pascal" as="xs:string">
      <xsl:param name="raw" as="xs:string"/>
      <xsl:sequence select="string-join(for $part in tokenize($raw, '-') return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
   </xsl:function>

   <xsl:function name="f:elementTypes" as="xs:string*">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:variable name="raw" select="if ($value instance of xs:string) then normalize-space($value) else ''"/>
      <xsl:variable name="pascal" select="f:pascal($raw)"/>
      <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || $pascal || '$'"/>
      <xsl:choose>
         <xsl:when test="$raw = ''">
            <xsl:message terminate="yes">rules.json: <xsl:value-of select="$where"/> is missing (text).</xsl:message>
         </xsl:when>
         <xsl:when test="$pascal = $types"><xsl:sequence select="$pascal"/></xsl:when>
         <xsl:when test="map:contains($groups, $group)"><xsl:sequence select="$groups($group)"/></xsl:when>
         <xsl:otherwise>
            <xsl:message terminate="yes">rules.json: <xsl:value-of select="$where"/> "<xsl:value-of select="$raw"/>" is not an Archi element type. Use a name such as application-component or ApplicationComponent, or a group such as $ApplicationElements$.</xsl:message>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <xsl:function name="f:relationship" as="xs:string">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:variable name="raw" select="if ($value instance of xs:string) then normalize-space($value) else ''"/>
      <xsl:variable name="pascal" select="f:pascal($raw)"/>
      <xsl:variable name="full" select="if (ends-with($pascal, 'Relationship')) then $pascal else $pascal || 'Relationship'"/>
      <xsl:choose>
         <xsl:when test="$full = $relationships"><xsl:sequence select="$full"/></xsl:when>
         <xsl:otherwise>
            <xsl:message terminate="yes">rules.json: <xsl:value-of select="$where"/> "<xsl:value-of select="$raw"/>" is not an Archi relationship. Use one of: <xsl:value-of select="for $r in $relationships return lower-case(replace(substring-before($r, 'Relationship'), '([a-z])([A-Z])', '$1-$2')) || '-relationship'" separator=", "/>.</xsl:message>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <xsl:function name="f:properties" as="element()*">
      <xsl:param name="value"/>
      <xsl:param name="end" as="xs:string"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:if test="exists($value) and not($value instance of array(*))">
         <xsl:message terminate="yes">rules.json: <xsl:value-of select="$where"/> must be an array of { "key": ..., "value": ... } objects.</xsl:message>
      </xsl:if>
      <xsl:for-each select="$value?*">
         <xsl:if test="not(. instance of map(*)) or not(.?key instance of xs:string) or normalize-space(.?key) = ''
                       or not(.?value instance of xs:string)">
            <xsl:message terminate="yes">rules.json: <xsl:value-of select="$where"/> must be an array of { "key": ..., "value": ... } objects with text values.</xsl:message>
         </xsl:if>
         <xsl:element name="{$end}">
            <xsl:attribute name="key" select="normalize-space(.?key)"/>
            <xsl:attribute name="value" select=".?value"/>
         </xsl:element>
      </xsl:for-each>
   </xsl:function>

   <xsl:template match="/">
      <!-- Viewpoint name -> id: Archi's own, then the enterprise ones (same id rule as viewpoints.xsl) -->
      <xsl:variable name="enterprise" select="parse-json(unparsed-text($viewpoints))"/>
      <xsl:variable name="known" as="map(xs:string, xs:string)" select="map:merge((
            for $v in /viewpoints/viewpoint return map:entry(normalize-space($v/name[1]), string($v/@id)),
            for $v in $enterprise?viewpoints?* return map:entry($enterprise?prefix || normalize-space($v?name),
                  'enterprise_' || replace(lower-case(normalize-space($v?name)), '[^a-z0-9]+', '_'))
         ), map { 'duplicates': 'use-first' })"/>

      <xsl:variable name="config" select="parse-json(unparsed-text($rules))"/>
      <xsl:if test="not($config instance of array(*))">
         <xsl:message terminate="yes">rules.json: the file must be an array of { "viewpointName": ..., "rules": [...] } objects.</xsl:message>
      </xsl:if>

      <rules>
         <xsl:for-each select="$config?*">
            <xsl:variable name="i" select="position()"/>
            <xsl:if test="not(. instance of map(*)) or not(.?viewpointName instance of xs:string) or not(.?rules instance of array(*))">
               <xsl:message terminate="yes">rules.json: entry <xsl:value-of select="$i"/> needs a "viewpointName" (text) and a "rules" array.</xsl:message>
            </xsl:if>
            <xsl:variable name="name" select="normalize-space(.?viewpointName)"/>
            <xsl:if test="not(map:contains($known, $name))">
               <xsl:message terminate="yes">rules.json: viewpoint "<xsl:value-of select="$name"/>" does not exist. Use a name as shown in Archi, such as one of: <xsl:value-of select="sort(map:keys($known))" separator=", "/>.</xsl:message>
            </xsl:if>
            <xsl:if test="exists($config?*[position() lt $i][. instance of map(*)][normalize-space(string(.?viewpointName)) = $name])">
               <xsl:message terminate="yes">rules.json: viewpoint "<xsl:value-of select="$name"/>" is listed more than once; put all its rules in one entry.</xsl:message>
            </xsl:if>

            <viewpoint id="{$known($name)}" name="{$name}">
               <xsl:for-each select=".?rules?*">
                  <xsl:variable name="n" select="position()"/>
                  <xsl:variable name="where" select="'&quot;' || $name || '&quot; rule ' || $n"/>
                  <xsl:if test="not(. instance of map(*))">
                     <xsl:message terminate="yes">rules.json: <xsl:value-of select="$where"/> must be an object.</xsl:message>
                  </xsl:if>
                  <xsl:variable name="allowed" select="if (.?allowed instance of xs:string) then lower-case(normalize-space(.?allowed)) else ''"/>
                  <xsl:if test="not($allowed = ('yes', 'no', 'exception'))">
                     <xsl:message terminate="yes">rules.json: <xsl:value-of select="$where"/> "allowed" must be "yes", "no" or "exception".</xsl:message>
                  </xsl:if>
                  <xsl:if test="exists(.?reason) and not(.?reason instance of xs:string)">
                     <xsl:message terminate="yes">rules.json: <xsl:value-of select="$where"/> "reason" must be text.</xsl:message>
                  </xsl:if>
                  <rule number="{$n}"
                        sourceTypes="{f:elementTypes(.?elementType, $where || ' elementType')}"
                        relationship="{f:relationship(.?connectionType, $where || ' connectionType')}"
                        targetTypes="{f:elementTypes(.?targetElementType, $where || ' targetElementType')}"
                        allowed="{$allowed}">
                     <xsl:if test="exists(.?reason)">
                        <xsl:attribute name="reason" select="normalize-space(.?reason)"/>
                     </xsl:if>
                     <xsl:sequence select="f:properties(.?elementProperties, 'source', $where || ' elementProperties')"/>
                     <xsl:sequence select="f:properties(.?targetProperties, 'target', $where || ' targetProperties')"/>
                  </rule>
               </xsl:for-each>
            </viewpoint>
         </xsl:for-each>
      </rules>
   </xsl:template>
</xsl:stylesheet>
