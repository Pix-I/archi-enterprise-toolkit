<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns the files of config/model/rules/ ($rulesDir, a URL, and $rulesFiles, their
  names separated by "/") into rules.xml, which the plugin reads at runtime:

    <rules>
       <diagramType name="Application Architecture Diagram">
          <rule number="1" sourceTypes="ApplicationComponent" relationships="ServingRelationship"
                targetTypes="ApplicationComponent" severity="error" reason="...">
             <source key="Vital" value="global"/>
             <target key="Status" value="New"/>
             <fix type="create-object" name="{target} service" elementType="ApplicationService"
                  sourceRelationship="ServingRelationship" targetRelationship="RealizationRelationship"/>
          </rule>
          <viewRule number="2" types="ApplicationComponent" max="9" severity="warning" reason="...">
             <source key="Status" value="New"/>
          </viewRule>
          <elementRule number="3" types="ApplicationService" severity="error" reason="...">
             <required key="Owner"/>
             <link relationships="RealizationRelationship" types="ApplicationComponent"/>
          </elementRule>
       </diagramType>
    </rules>

  Each file is one diagram type: its name without .json is the diagram type (shown in
  the Validate menu), and it holds an array of rules; see rules.md for the full description:
    [
      {
        "elementType": "application-component",
        "elementProperties": [ { "key": "Vital", "value": "global" } ],
        "connectionType": "serving-relationship",
        "targetElementType": "application-component",
        "targetProperties": [],
        "severity": "info" | "warning" | "error",
        "reason": "...",
        "description": "...",
        "fix": { "type": "remove" }
      }
    ]

  A rule with "count" is a view rule instead: it limits how many elements of those
  types (each element once, however often it is drawn) a view may hold:
      { "count": "application-component", "max": 9, "min": 1, "elementProperties": [...],
        "severity": "warning", "reason": "...", "description": "..." }

  A property can have "match": "contains" (the value is one item of a comma-separated
  list, case ignored; written match="contains") and "realizedBy": element types (the
  property is read from the elements of these types that realize the element; written
  realizedBy="ApplicationComponent").

  A connection rule can also have "connectionProperties" (properties the relationship must
  have to match, written <connection key value/>) and "requiredProperties" (it then
  matches only relationships missing one of these keys, written <required key/>).

  A rule with "requiredLink", or with "requiredProperties" but no "connectionType", is an
  element rule: each element of "elementType" drawn on the view must have the properties,
  and a connection on the view to or from an element of the link's type, and with
  "realName": true a real name (not empty, not a type's default name such as
  "Application Component", even with " (copy)" appended; written realName="true"):
      { "elementType": "application-service", "requiredProperties": ["Owner"],
        "requiredLink": { "connectionType": "realization", "elementType": "application-component" } }
  It needs "max" or "min" (whole numbers), and can't have the connection rule fields.

  Each other rule describes a connection that breaks the rules. Element types take Archi
  names in PascalCase or kebab-case, groups such as $ApplicationElements$, "any", or
  an array of them.
  connectionType takes a relationship name (serving, serving-relationship or
  ServingRelationship), an array of them, "any", or { "except": [ ... ] }.
  severity defaults to "error". elementProperties, targetProperties, reason, fix and
  description are optional. description is a note for whoever writes the rules: it is
  checked (text) but left out of rules.xml, so Archi never shows it. fix is one of:
    { "type": "remove" }
    { "type": "update-property", "element": "source" | "target", "key": "...", "value": "..." }
    { "type": "update-relationship", "relationship": "serving" }
    { "type": "create-object", "object": { "name": "...", "elementType": "...",
                                           "source": "serving", "target": "realization" } }
  An element rule can have a "change-type" fix (written <fix type="change-type" elementType/>):
    { "type": "change-type", "elementType": "business-actor" }
  With no other check, the rule lists every element of its "elementType" on the view.

  XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      xmlns:f="urn:local"
      xmlns:err="http://www.w3.org/2005/xqt-errors"
      exclude-result-prefixes="#all">
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <!-- The rules folder (a URL ending in /) and its file names, separated by "/" -->
   <xsl:param name="rulesDir" as="xs:string" required="yes"/>
   <xsl:param name="rulesFiles" as="xs:string" required="yes"/>

   <xsl:variable name="types" select="($allElements, 'Grouping', 'Junction')"/>
   <xsl:variable name="relationships" select="('AccessRelationship', 'AggregationRelationship', 'AssignmentRelationship',
         'AssociationRelationship', 'CompositionRelationship', 'FlowRelationship', 'InfluenceRelationship',
         'RealizationRelationship', 'ServingRelationship', 'SpecializationRelationship', 'TriggeringRelationship')"/>

   <!-- application-component -> ApplicationComponent -->
   <xsl:function name="f:pascal" as="xs:string">
      <xsl:param name="raw" as="xs:string"/>
      <xsl:sequence select="string-join(for $part in tokenize($raw, '-') return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
   </xsl:function>

   <!-- elementType / targetElementType: one type or group, "any", or an array of them -->
   <xsl:function name="f:elementTypes" as="xs:string*">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:choose>
         <xsl:when test="$value instance of array(*)">
            <xsl:if test="array:size($value) = 0">
               <xsl:message terminate="yes"><xsl:value-of select="$where"/> is an empty array.</xsl:message>
            </xsl:if>
            <xsl:sequence select="distinct-values(for $v in $value?* return f:elementTypeOrGroup($v, $where))"/>
         </xsl:when>
         <xsl:otherwise>
            <xsl:sequence select="f:elementTypeOrGroup($value, $where)"/>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <xsl:function name="f:elementTypeOrGroup" as="xs:string*">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:variable name="raw" select="if ($value instance of xs:string) then normalize-space($value) else ''"/>
      <xsl:variable name="pascal" select="f:pascal($raw)"/>
      <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || $pascal || '$'"/>
      <xsl:choose>
         <xsl:when test="$raw = ''">
            <xsl:message terminate="yes"><xsl:value-of select="$where"/> is missing (text).</xsl:message>
         </xsl:when>
         <xsl:when test="lower-case($raw) = 'any'"><xsl:sequence select="$types"/></xsl:when>
         <xsl:when test="$pascal = $types"><xsl:sequence select="$pascal"/></xsl:when>
         <xsl:when test="map:contains($groups, $group)"><xsl:sequence select="$groups($group)"/></xsl:when>
         <xsl:otherwise>
            <xsl:message terminate="yes"><xsl:value-of select="$where"/> "<xsl:value-of select="$raw"/>" is not an Archi element type. Use a name such as application-component or ApplicationComponent, a group such as $ApplicationElements$, or "any".</xsl:message>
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
            <xsl:message terminate="yes"><xsl:value-of select="$where"/> "<xsl:value-of select="$raw"/>" is not an Archi relationship. Use "any" or one of: <xsl:value-of select="for $r in $relationships return lower-case(replace(substring-before($r, 'Relationship'), '([a-z])([A-Z])', '$1-$2')) || '-relationship'" separator=", "/>.</xsl:message>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <!-- connectionType: one relationship, an array of them, "any", or { "except": [...] } -->
   <xsl:function name="f:relationships" as="xs:string+">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:choose>
         <xsl:when test="$value instance of xs:string and lower-case(normalize-space($value)) = 'any'">
            <xsl:sequence select="$relationships"/>
         </xsl:when>
         <xsl:when test="$value instance of map(*)">
            <xsl:if test="not(map:keys($value) = 'except') or count(map:keys($value)) ne 1">
               <xsl:message terminate="yes"><xsl:value-of select="$where"/> as an object must be { "except": [ ... ] }.</xsl:message>
            </xsl:if>
            <xsl:variable name="left" select="$relationships[not(. = f:relationships($value?except, $where || ' except'))]"/>
            <xsl:if test="empty($left)">
               <xsl:message terminate="yes"><xsl:value-of select="$where"/> excepts every relationship.</xsl:message>
            </xsl:if>
            <xsl:sequence select="$left"/>
         </xsl:when>
         <xsl:when test="$value instance of array(*)">
            <xsl:if test="array:size($value) = 0">
               <xsl:message terminate="yes"><xsl:value-of select="$where"/> is an empty array.</xsl:message>
            </xsl:if>
            <xsl:sequence select="distinct-values(for $v in $value?* return f:relationship($v, $where))"/>
         </xsl:when>
         <xsl:otherwise>
            <xsl:sequence select="f:relationship($value, $where)"/>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <!-- One element type, not a group (the type of an object to create) -->
   <xsl:function name="f:elementType" as="xs:string">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:variable name="raw" select="if ($value instance of xs:string) then normalize-space($value) else ''"/>
      <xsl:variable name="pascal" select="f:pascal($raw)"/>
      <xsl:if test="not($pascal = $allElements)">
         <xsl:message terminate="yes"><xsl:value-of select="$where"/> "<xsl:value-of select="$raw"/>" must be one Archi element type, such as application-service.</xsl:message>
      </xsl:if>
      <xsl:sequence select="$pascal"/>
   </xsl:function>

   <xsl:function name="f:text" as="xs:string?">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:param name="required" as="xs:boolean"/>
      <xsl:if test="exists($value) and not($value instance of xs:string)">
         <xsl:message terminate="yes"><xsl:value-of select="$where"/> must be text.</xsl:message>
      </xsl:if>
      <xsl:if test="$required and normalize-space(string($value)) = ''">
         <xsl:message terminate="yes"><xsl:value-of select="$where"/> is missing (text).</xsl:message>
      </xsl:if>
      <xsl:sequence select="if (exists($value)) then string($value) else ()"/>
   </xsl:function>

   <!-- Whether a fix is a Change type fix ("Change type" and change-type are both accepted) -->
   <xsl:function name="f:changeType" as="xs:boolean">
      <xsl:param name="fix"/>
      <xsl:sequence select="$fix instance of map(*) and $fix?type instance of xs:string
            and replace(lower-case(normalize-space($fix?type)), '[\s_]+', '-') = 'change-type'"/>
   </xsl:function>

   <!-- The optional fix: "Update property" and update-property are both accepted -->
   <xsl:function name="f:fix" as="element()?">
      <xsl:param name="fix"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:if test="exists($fix)">
         <xsl:if test="not($fix instance of map(*)) or not($fix?type instance of xs:string)">
            <xsl:message terminate="yes"><xsl:value-of select="$where"/> must be an object with a "type".</xsl:message>
         </xsl:if>
         <xsl:variable name="type" select="replace(lower-case(normalize-space($fix?type)), '[\s_]+', '-')"/>
         <fix type="{$type}">
            <xsl:choose>
               <xsl:when test="$type = ('remove', 'remove-relationship')">
                  <xsl:attribute name="type" select="'remove'"/>
               </xsl:when>
               <xsl:when test="$type = 'update-property'">
                  <xsl:variable name="element" select="lower-case(normalize-space(string(($fix?element, 'source')[1])))"/>
                  <xsl:if test="not($element = ('source', 'target', 'both'))">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> "element" must be "source", "target" or "both".</xsl:message>
                  </xsl:if>
                  <xsl:attribute name="element" select="$element"/>
                  <xsl:attribute name="key" select="normalize-space(f:text($fix?key, $where || ' key', true()))"/>
                  <xsl:if test="exists($fix?value)">
                     <xsl:attribute name="value" select="f:text($fix?value, $where || ' value', false())"/>
                  </xsl:if>
               </xsl:when>
               <xsl:when test="$type = 'update-relationship'">
                  <xsl:attribute name="relationship" select="f:relationship($fix?relationship, $where || ' relationship')"/>
               </xsl:when>
               <xsl:when test="$type = 'create-object'">
                  <xsl:variable name="object" select="$fix?object"/>
                  <xsl:if test="not($object instance of map(*))">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> needs an "object" with "name", "elementType", and optionally "source" and "target".</xsl:message>
                  </xsl:if>
                  <xsl:attribute name="name" select="normalize-space(f:text($object?name, $where || ' object name', true()))"/>
                  <xsl:attribute name="elementType" select="f:elementType($object?elementType, $where || ' object elementType')"/>
                  <xsl:if test="exists($object?source)">
                     <xsl:attribute name="sourceRelationship" select="f:relationship($object?source, $where || ' object source')"/>
                  </xsl:if>
                  <xsl:if test="exists($object?target)">
                     <xsl:attribute name="targetRelationship" select="f:relationship($object?target, $where || ' object target')"/>
                  </xsl:if>
               </xsl:when>
               <xsl:when test="$type = 'change-type'">
                  <xsl:attribute name="elementType" select="f:elementType($fix?elementType, $where || ' elementType')"/>
               </xsl:when>
               <xsl:otherwise>
                  <xsl:message terminate="yes"><xsl:value-of select="$where"/> type "<xsl:value-of select="$fix?type"/>" is not supported. Use "remove", "update-property", "update-relationship", "create-object" or, in an element rule, "change-type".</xsl:message>
               </xsl:otherwise>
            </xsl:choose>
         </fix>
      </xsl:if>
   </xsl:function>

   <!-- min / max of a view rule: a whole number, 0 or more -->
   <xsl:function name="f:limit" as="xs:integer?">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:if test="exists($value)">
         <xsl:if test="not($value instance of xs:double) or $value lt 0 or $value ne floor($value)">
            <xsl:message terminate="yes"><xsl:value-of select="$where"/> must be a whole number, 0 or more (e.g. 9, without quotes).</xsl:message>
         </xsl:if>
         <xsl:sequence select="xs:integer($value)"/>
      </xsl:if>
   </xsl:function>

   <xsl:function name="f:properties" as="element()*">
      <xsl:param name="value"/>
      <xsl:param name="end" as="xs:string"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:if test="exists($value) and not($value instance of array(*))">
         <xsl:message terminate="yes"><xsl:value-of select="$where"/> must be an array of { "key": ..., "value": ... } objects.</xsl:message>
      </xsl:if>
      <xsl:for-each select="$value?*">
         <!-- "value": a text; null (no value: the property is missing or empty); or an array of
              these, any of which matches. JSON null is the empty sequence. -->
         <xsl:variable name="alternatives" as="array(*)?" select="if (. instance of map(*) and .?value instance of array(*)) then .?value
                       else if (. instance of map(*) and map:contains(., 'value')) then [.?value] else ()"/>
         <xsl:if test="not(. instance of map(*)) or not(.?key instance of xs:string) or normalize-space(.?key) = ''
                       or empty($alternatives) or array:size($alternatives) = 0
                       or (some $i in 1 to array:size($alternatives) satisfies
                            (exists($alternatives($i)) and not($alternatives($i) instance of xs:string)))">
            <xsl:message terminate="yes"><xsl:value-of select="$where"/> must be an array of { "key": ..., "value": ... } objects. A value is a text, null (no value), or an array of these, e.g. ["Existing", null].</xsl:message>
         </xsl:if>
         <xsl:for-each select="map:keys(.)[not(. = ('key', 'value', 'match', 'realizedBy'))]">
            <xsl:message terminate="yes"><xsl:value-of select="$where"/> has "<xsl:value-of select="."/>", which isn't known. A property has "key", "value", and optionally "match" and "realizedBy".</xsl:message>
         </xsl:for-each>
         <xsl:if test="exists(.?realizedBy) and $end = 'connection'">
            <xsl:message terminate="yes"><xsl:value-of select="$where"/> can't have "realizedBy": only elements are realized.</xsl:message>
         </xsl:if>
         <xsl:if test="exists(.?match) and not(.?match instance of xs:string and lower-case(normalize-space(.?match)) = ('exact', 'contains'))">
            <xsl:message terminate="yes"><xsl:value-of select="$where"/> "match" must be "exact" (the default) or "contains" (one item of a comma-separated list, upper and lower case ignored).</xsl:message>
         </xsl:if>
         <xsl:element name="{$end}">
            <xsl:attribute name="key" select="normalize-space(.?key)"/>
            <xsl:if test="lower-case(normalize-space(string(.?match))) = 'contains'">
               <xsl:attribute name="match" select="'contains'"/>
            </xsl:if>
            <xsl:if test="exists(.?realizedBy)">
               <xsl:attribute name="realizedBy" select="f:elementTypes(.?realizedBy, $where || ' realizedBy')"/>
            </xsl:if>
            <xsl:variable name="texts" select="for $i in 1 to array:size($alternatives) return $alternatives($i)"/>
            <xsl:if test="some $i in 1 to array:size($alternatives) satisfies empty($alternatives($i))">
               <xsl:attribute name="none" select="'true'"/>
            </xsl:if>
            <xsl:choose>
               <xsl:when test="count($texts) = 1 and array:size($alternatives) = 1">
                  <xsl:attribute name="value" select="$texts"/>
               </xsl:when>
               <xsl:otherwise>
                  <xsl:for-each select="$texts"><value><xsl:value-of select="."/></value></xsl:for-each>
               </xsl:otherwise>
            </xsl:choose>
         </xsl:element>
      </xsl:for-each>
   </xsl:function>

   <!-- requiredProperties: an array of property keys -->
   <xsl:function name="f:required" as="element()*">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:if test="exists($value) and (not($value instance of array(*)) or array:size($value) = 0
                    or (some $k in $value?* satisfies (not($k instance of xs:string) or normalize-space($k) = '')))">
         <xsl:message terminate="yes"><xsl:value-of select="$where"/> must be an array of property names, e.g. ["Owner"].</xsl:message>
      </xsl:if>
      <xsl:for-each select="$value?*">
         <required key="{normalize-space(.)}"/>
      </xsl:for-each>
   </xsl:function>

   <!-- requiredLink: { "connectionType": ..., "elementType": ... } -->
   <xsl:function name="f:link" as="element()?">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:if test="exists($value)">
         <xsl:if test="not($value instance of map(*)) or empty($value?connectionType) or empty($value?elementType)
                       or (some $k in map:keys($value) satisfies not($k = ('connectionType', 'elementType')))">
            <xsl:message terminate="yes"><xsl:value-of select="$where"/> must be { "connectionType": ..., "elementType": ... }: the connection the element must have on the view, and the type of the element at its other end.</xsl:message>
         </xsl:if>
         <link relationships="{f:relationships($value?connectionType, $where || ' connectionType')}"
               types="{f:elementTypes($value?elementType, $where || ' elementType')}"/>
      </xsl:if>
   </xsl:function>

   <xsl:template match="/">
      <!-- One file per diagram type, in name order -->
      <xsl:variable name="files" select="sort(tokenize($rulesFiles, '/')[ends-with(lower-case(.), '.json')], (), function($f) { lower-case($f) })"/>
      <rules>
         <xsl:for-each select="$files">
            <xsl:variable name="file" select="."/>
            <xsl:variable name="name" select="normalize-space(replace($file, '\.[jJ][sS][oO][nN]$', ''))"/>
            <xsl:variable name="label" select="'rules/' || $file"/>
            <xsl:if test="$name = ''">
               <xsl:message terminate="yes"><xsl:value-of select="$label"/>: the file name is the diagram type, so it can't be empty.</xsl:message>
            </xsl:if>
            <xsl:if test="count($files[lower-case(normalize-space(replace(., '\.[jJ][sS][oO][nN]$', ''))) = lower-case($name)]) gt 1">
               <xsl:message terminate="yes"><xsl:value-of select="$label"/>: another file has the same name (upper and lower case count as the same).</xsl:message>
            </xsl:if>
            <xsl:variable name="text" as="xs:string">
               <xsl:try select="unparsed-text(resolve-uri(encode-for-uri($file), $rulesDir), 'UTF-8')">
                  <xsl:catch>
                     <xsl:message terminate="yes"><xsl:value-of select="$label"/>: the file can't be read as UTF-8 text.</xsl:message>
                  </xsl:catch>
               </xsl:try>
            </xsl:variable>
            <xsl:variable name="rulesOfType" as="item()?">
               <xsl:try select="parse-json($text)">
                  <xsl:catch>
                     <xsl:message terminate="yes"><xsl:value-of select="$label"/>: the file is not valid JSON: <xsl:value-of select="$err:description"/></xsl:message>
                  </xsl:catch>
               </xsl:try>
            </xsl:variable>
            <xsl:if test="not($rulesOfType instance of array(*))">
               <xsl:message terminate="yes"><xsl:value-of select="$label"/>: the file must be an array of rules: [ { "elementType": ..., "connectionType": ..., "targetElementType": ... } ].</xsl:message>
            </xsl:if>

            <diagramType name="{$name}">
               <xsl:for-each select="$rulesOfType?*">
                  <xsl:variable name="n" select="position()"/>
                  <xsl:variable name="where" select="$label || ': rule ' || $n"/>
                  <xsl:if test="not(. instance of map(*))">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> must be an object.</xsl:message>
                  </xsl:if>
                  <xsl:if test="exists(.?allowed)">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> uses "allowed", which is replaced by "severity": "info", "warning" or "error". Each rule now describes a connection that breaks the rules (see rules.md).</xsl:message>
                  </xsl:if>
                  <xsl:variable name="severity" select="if (exists(.?severity)) then lower-case(normalize-space(string(.?severity))) else 'error'"/>
                  <xsl:if test="not($severity = ('info', 'warning', 'error'))">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> "severity" must be "info", "warning" or "error".</xsl:message>
                  </xsl:if>
                  <xsl:if test="exists(.?description) and not(.?description instance of xs:string)">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> "description" must be text.</xsl:message>
                  </xsl:if>
                  <xsl:if test="exists(.?reason) and not(.?reason instance of xs:string)">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> "reason" must be text.</xsl:message>
                  </xsl:if>
                  <xsl:choose>
                  <xsl:when test="map:contains(., 'count')">
                     <!-- a view rule: how many elements of these types the view may hold -->
                     <xsl:for-each select="('elementType', 'connectionType', 'targetElementType', 'targetProperties', 'connectionProperties', 'requiredProperties', 'requiredLink', 'realName', 'fix')[map:contains(current(), .)]">
                        <xsl:message terminate="yes"><xsl:value-of select="$where"/> is a view rule (it has "count"), so it can't have "<xsl:value-of select="."/>". A view rule has "count", "min" and/or "max", and optionally "elementProperties", "severity", "reason" and "description".</xsl:message>
                     </xsl:for-each>
                     <xsl:variable name="min" select="f:limit(.?min, $where || ' min')"/>
                     <xsl:variable name="max" select="f:limit(.?max, $where || ' max')"/>
                     <xsl:if test="empty($min) and empty($max)">
                        <xsl:message terminate="yes"><xsl:value-of select="$where"/> needs "max" or "min" (or both): how many the view may hold, e.g. "max": 9.</xsl:message>
                     </xsl:if>
                     <xsl:if test="exists($min) and exists($max) and $min gt $max">
                        <xsl:message terminate="yes"><xsl:value-of select="$where"/> "min" (<xsl:value-of select="$min"/>) is more than "max" (<xsl:value-of select="$max"/>).</xsl:message>
                     </xsl:if>
                     <viewRule number="{$n}" types="{f:elementTypes(.?count, $where || ' count')}" severity="{$severity}">
                        <xsl:if test="exists($min)"><xsl:attribute name="min" select="$min"/></xsl:if>
                        <xsl:if test="exists($max)"><xsl:attribute name="max" select="$max"/></xsl:if>
                        <xsl:if test="exists(.?reason)">
                           <xsl:attribute name="reason" select="normalize-space(.?reason)"/>
                        </xsl:if>
                        <xsl:sequence select="f:properties(.?elementProperties, 'source', $where || ' elementProperties')"/>
                     </viewRule>
                  </xsl:when>
                  <xsl:when test="map:contains(., 'requiredLink') or map:contains(., 'realName') or (not(map:contains(., 'connectionType')) and (map:contains(., 'requiredProperties') or f:changeType(.?fix)))">
                     <!-- an element rule: what each element drawn on the view must have -->
                     <xsl:for-each select="('connectionType', 'targetElementType', 'targetProperties', 'connectionProperties')[map:contains(current(), .)]">
                        <xsl:message terminate="yes"><xsl:value-of select="$where"/> is an element rule (it has "requiredLink", "realName", a "change-type" fix, or "requiredProperties" without "connectionType"), so it can't have "<xsl:value-of select="."/>". An element rule has "elementType", one or more of "requiredProperties", "requiredLink", "realName" and a "change-type" fix, and optionally "elementProperties", "severity", "reason" and "description".</xsl:message>
                     </xsl:for-each>
                     <xsl:if test="exists(.?fix) and not(f:changeType(.?fix))">
                        <xsl:message terminate="yes"><xsl:value-of select="$where"/> is an element rule, so its fix can only be "change-type".</xsl:message>
                     </xsl:if>
                     <xsl:if test="map:contains(., 'realName') and not(.?realName instance of xs:boolean)">
                        <xsl:message terminate="yes"><xsl:value-of select="$where"/> "realName" must be true or false (without quotes).</xsl:message>
                     </xsl:if>
                     <xsl:if test="not(.?realName = true()) and empty(.?requiredProperties) and empty(.?requiredLink) and not(f:changeType(.?fix))">
                        <xsl:message terminate="yes"><xsl:value-of select="$where"/> checks nothing: an element rule needs "requiredProperties", "requiredLink", "realName": true or a "change-type" fix.</xsl:message>
                     </xsl:if>
                     <elementRule number="{$n}" types="{f:elementTypes(.?elementType, $where || ' elementType')}" severity="{$severity}">
                        <xsl:if test=".?realName = true()"><xsl:attribute name="realName" select="'true'"/></xsl:if>
                        <xsl:if test="exists(.?reason)">
                           <xsl:attribute name="reason" select="normalize-space(.?reason)"/>
                        </xsl:if>
                        <xsl:sequence select="f:properties(.?elementProperties, 'source', $where || ' elementProperties')"/>
                        <xsl:sequence select="f:required(.?requiredProperties, $where || ' requiredProperties')"/>
                        <xsl:sequence select="f:link(.?requiredLink, $where || ' requiredLink')"/>
                        <xsl:sequence select="f:fix(.?fix, $where || ' fix')"/>
                     </elementRule>
                  </xsl:when>
                  <xsl:otherwise>
                  <xsl:if test="f:changeType(.?fix)">
                     <xsl:message terminate="yes"><xsl:value-of select="$where"/> has a "change-type" fix, which changes an element: it is for element rules, so leave out "connectionType" and the other connection fields.</xsl:message>
                  </xsl:if>
                  <rule number="{$n}"
                        sourceTypes="{f:elementTypes(.?elementType, $where || ' elementType')}"
                        relationships="{f:relationships(.?connectionType, $where || ' connectionType')}"
                        targetTypes="{f:elementTypes(.?targetElementType, $where || ' targetElementType')}"
                        severity="{$severity}">
                     <xsl:if test="exists(.?reason)">
                        <xsl:attribute name="reason" select="normalize-space(.?reason)"/>
                     </xsl:if>
                     <xsl:sequence select="f:properties(.?elementProperties, 'source', $where || ' elementProperties')"/>
                     <xsl:sequence select="f:properties(.?targetProperties, 'target', $where || ' targetProperties')"/>
                     <xsl:sequence select="f:properties(.?connectionProperties, 'connection', $where || ' connectionProperties')"/>
                     <xsl:sequence select="f:required(.?requiredProperties, $where || ' requiredProperties')"/>
                     <xsl:sequence select="f:fix(.?fix, $where || ' fix')"/>
                  </rule>
                  </xsl:otherwise>
                  </xsl:choose>
               </xsl:for-each>
            </diagramType>
         </xsl:for-each>
      </rules>
   </xsl:template>
</xsl:stylesheet>
