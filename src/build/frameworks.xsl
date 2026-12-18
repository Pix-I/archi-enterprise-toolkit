<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/views/frameworks.json ($frameworks, a URL) into frameworks.xml, which
  the plugin reads at runtime:

    <frameworks propertyName="framework" elementTypes="ApplicationComponent">
       <framework value="java" label="Java" relationship="ServingRelationship"
                  zoneType="Node" zoneName="K8-cluster"/>
    </frameworks>

  The JSON file:
    {
      "elementType": "application-component",     elements to look at (a type or a group)
      "propertyName": "framework",                property holding the framework
      "frameworks": [
        {
          "framework": "Java",                    property value (case and spaces ignored)
          "relationship": "serving",              relationship from the zone to the element
          "zone": { "elementType": "node", "name": "K8-cluster" }   element that holds it
        }
      ]
    }

  The relationship must be one Archi allows from the zone's type to every element type;
  the input document is Archi's relationships.xml (src/archi), and $keys is a URL to
  Archi's relationships-keys.xml. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      xmlns:f="urn:local"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:param name="frameworks" as="xs:string" required="yes"/>
   <xsl:param name="keys" as="xs:string" required="yes"/>

   <xsl:variable name="types" select="($allElements, 'Grouping', 'Junction')"/>
   <xsl:variable name="rules" select="/relationships"/>
   <xsl:variable name="letters" select="doc($keys)//key"/>

   <!-- application-component -> ApplicationComponent -->
   <xsl:function name="f:pascal" as="xs:string">
      <xsl:param name="raw" as="xs:string"/>
      <xsl:sequence select="string-join(for $part in tokenize($raw, '-') return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
   </xsl:function>

   <xsl:function name="f:types" as="xs:string*">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:param name="groupsAllowed" as="xs:boolean"/>
      <xsl:variable name="raw" select="if ($value instance of xs:string) then normalize-space($value) else ''"/>
      <xsl:variable name="pascal" select="f:pascal($raw)"/>
      <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || $pascal || '$'"/>
      <xsl:choose>
         <xsl:when test="$pascal = $types"><xsl:sequence select="$pascal"/></xsl:when>
         <xsl:when test="$groupsAllowed and map:contains($groups, $group)"><xsl:sequence select="$groups($group)"/></xsl:when>
         <xsl:otherwise>
            <xsl:call-template name="config-error"><xsl:with-param name="text">frameworks.json: <xsl:value-of select="$where"/> "<xsl:value-of select="$raw"/>" is not an Archi element type. Use a name such as application-component or ApplicationComponent<xsl:if test="$groupsAllowed">, or a group such as $ApplicationElements$</xsl:if>.</xsl:with-param></xsl:call-template>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <xsl:template match="/">
      <xsl:variable name="config" select="cfg:json($frameworks)"/>
      <xsl:if test="not($config instance of map(*))
                    or not($config?propertyName instance of xs:string) or normalize-space($config?propertyName) = ''
                    or not($config?frameworks instance of array(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">frameworks.json: the file must be an object with "elementType", "propertyName" (text) and a "frameworks" array.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="elementTypes" select="f:types($config?elementType, 'elementType', true())"/>

      <frameworks propertyName="{normalize-space($config?propertyName)}" elementTypes="{$elementTypes}">
         <xsl:for-each select="$config?frameworks?*">
            <xsl:variable name="n" select="position()"/>
            <xsl:if test="not(. instance of map(*)) or not(.?framework instance of xs:string) or normalize-space(.?framework) = ''
                          or not(.?zone instance of map(*)) or not(.?zone?name instance of xs:string) or normalize-space(.?zone?name) = ''">
               <xsl:call-template name="config-error"><xsl:with-param name="text">frameworks.json: framework entry <xsl:value-of select="$n"/> needs a "framework" (text), a "relationship" and a "zone" with "elementType" and "name".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="value" select="lower-case(normalize-space(.?framework))"/>
            <xsl:variable name="where" select="'framework &quot;' || normalize-space(.?framework) || '&quot;'"/>
            <xsl:if test="exists($config?frameworks?*[position() lt $n][. instance of map(*)][lower-case(normalize-space(string(.?framework))) = $value])">
               <xsl:call-template name="config-error"><xsl:with-param name="text">frameworks.json: <xsl:value-of select="$where"/> is listed more than once.</xsl:with-param></xsl:call-template>
            </xsl:if>

            <xsl:variable name="zoneType" select="f:types(.?zone?elementType, $where || ' zone elementType', false())"/>
            <xsl:variable name="rawRelationship" select="if (.?relationship instance of xs:string) then normalize-space(.?relationship) else ''"/>
            <xsl:variable name="relationship" select="let $p := f:pascal($rawRelationship) return if (ends-with($p, 'Relationship')) then $p else $p || 'Relationship'"/>
            <xsl:variable name="letter" select="$letters[@relationship = $relationship]/@char"/>
            <xsl:if test="empty($letter)">
               <xsl:call-template name="config-error"><xsl:with-param name="text">frameworks.json: <xsl:value-of select="$where"/> relationship "<xsl:value-of select="$rawRelationship"/>" is not an Archi relationship. Use one of: <xsl:value-of select="for $r in $letters/@relationship return lower-case(replace(substring-before($r, 'Relationship'), '([a-z])([A-Z])', '$1-$2'))" separator=", "/>.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:for-each select="$elementTypes">
               <xsl:variable name="target" select="."/>
               <xsl:variable name="allowed" select="$rules/source[@concept = $zoneType]/target[@concept = $target]/@relations"/>
               <xsl:if test="not(contains(string($allowed), $letter))">
                  <xsl:call-template name="config-error"><xsl:with-param name="text">frameworks.json: <xsl:value-of select="$where"/>: Archi does not allow a <xsl:value-of select="$rawRelationship"/> relationship from <xsl:value-of select="$zoneType"/> to <xsl:value-of select="$target"/>. Allowed: <xsl:value-of select="for $c in string-to-codepoints(string($allowed)) return lower-case(substring-before($letters[@char = codepoints-to-string($c)]/@relationship, 'Relationship'))" separator=", "/>.</xsl:with-param></xsl:call-template>
               </xsl:if>
            </xsl:for-each>

            <framework value="{$value}" label="{normalize-space(.?framework)}" relationship="{$relationship}"
                       zoneType="{$zoneType}" zoneName="{normalize-space(.?zone?name)}"/>
         </xsl:for-each>
      </frameworks>
   </xsl:template>
</xsl:stylesheet>
